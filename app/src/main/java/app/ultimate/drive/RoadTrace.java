package app.ultimate.drive;

import java.util.ArrayList;
import java.util.List;

/** Experimental display only. Coordinates normalized to the source frame. */
public final class RoadTrace {
    public static final int WIDTH = 160, HEIGHT = 96;
    private float[] previous;
    private long last = -1;
    private int streak;
    private int nextId = 1;
    private final List<Track> tracks = new ArrayList<>();

    public static final class Track {
        public final int id;
        public final float x, y, width, height;
        public final int hits;
        final long time;
        Track(int id, float x, float y, float w, float h, int hits, long time) {
            this.id=id; this.x=x; this.y=y; width=w; height=h; this.hits=hits; this.time=time;
        }
    }

    /** Greedy one-to-one center and size matching. Never display an unobserved box. */
    public List<Track> match(long now, List<float[]> boxes) {
        List<Track> fresh = new ArrayList<>();
        tracks.removeIf(t -> now < t.time || now - t.time > 800);
        for (float[] b : boxes) {
            if (b.length != 4 || !(b[2] > b[0] && b[3] > b[1])) continue;
            float x=(b[0]+b[2])/2, y=(b[1]+b[3])/2, w=b[2]-b[0], h=b[3]-b[1];
            Track best=null;
            float cost=1;
            for (Track t : tracks) {
                if (w > 2*t.width || w*2 < t.width || h > 2*t.height || h*2 < t.height) continue;
                float dx=(x-t.x)/Math.max(.035f,w*.65f), dy=(y-t.y)/Math.max(.03f,h*.65f);
                float d=dx*dx+dy*dy+Math.abs(t.width-w)/(t.width+w);
                if (d < cost) { best=t; cost=d; }
            }
            if (best != null) tracks.remove(best);
            fresh.add(best == null ? new Track(nextId++,x,y,w,h,1,now) :
                new Track(best.id,.7f*x+.3f*best.x,.7f*y+.3f*best.y,w,h,best.hits+1,now));
            if (fresh.size() >= 24) break;
        }
        tracks.addAll(fresh);
        List<Track> confirmed = new ArrayList<>();
        for (Track t : fresh) if (t.hits >= 2) confirmed.add(t);
        return confirmed;
    }

    /** Find bright ridges with darker pavement on both sides, then fit converging segments. */
    public float[] lanes(long now, int[] rgb, float hood) {
        if (rgb.length != WIDTH*HEIGHT) throw new IllegalArgumentException("Expected 160x96");
        int bottom=Math.min(87, Math.round(hood*HEIGHT)-3);
        if (bottom < 56) { previous=null; streak=0; return null; }
        int top=Math.max(40,bottom-27);
        int[] y=new int[WIDTH];
        boolean[][] peaks=new boolean[12][WIDTH];
        for (int r=0;r<12;r++) {
            int row=top+(bottom-top)*r/11;
            for (int x=0;x<WIDTH;x++) {
                int p=rgb[row*WIDTH+x];
                y[x]=(3*((p>>16)&255)+6*((p>>8)&255)+(p&255))/10;
            }
            int offset=3+r/3;
            for(int x=offset;x<WIDTH-offset;x++)
                peaks[r][x]=y[x]>65 && y[x]-Math.max(y[x-offset],y[x+offset])>=17;
        }
        int best=0;
        float[] found=null;
        for(int center=62;center<=110;center+=3) for(int half=4;half<=22;half+=3) {
            int left=center-half, right=center+half;
            int ls=0, rs=0, lx=0, rx=0;
            for(int spread=12;spread<=78;spread+=3) {
                int a=votes(peaks,left,-spread), b=votes(peaks,right,spread);
                if(a>ls){ls=a;lx=left-spread;}
                if(b>rs){rs=b;rx=right+spread;}
            }
            if(ls>=6 && rs>=6 && ls+rs>best && lx<85 && rx>90 && rx-lx>=49 && rx-lx<=165) {
                best=ls+rs;
                found=new float[]{left/160f,right/160f,top/96f,lx/160f,rx/160f,bottom/96f};
            }
        }
        if(found==null || previous==null || now<=last || now-last>900 ||
            Math.abs(found[3]-previous[3])>.13f || Math.abs(found[4]-previous[4])>.13f) streak=0;
        if(found!=null && streak>0) for(int i=0;i<6;i++) found[i]=.6f*found[i]+.4f*previous[i];
        last=now; previous=found;
        return found!=null && ++streak>=3 ? found.clone() : null;
    }
    private static int votes(boolean[][] rows,int start,int delta) {
        int count=0;
        for(int r=0;r<12;r++) {
            int x=start+Math.round(delta*r/11f);
            if(x>0 && x<WIDTH-1 && (rows[r][x] || rows[r][x-1] || rows[r][x+1])) count++;
        }
        return count;
    }
}
