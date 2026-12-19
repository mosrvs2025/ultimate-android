package app.ultimate.drive;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

public class RoadTraceTest {
    @Test public void markingsNeedThreeConsistentFramesAndDropImmediately() {
        int[] image = new int[160*96];
        RoadTrace t = new RoadTrace();
        for(int y=45;y<=72;y++) {
            int d=10+(y-45)*42/27;
            for(int dx=-1;dx<=1;dx++) {
                image[y*160+80-d+dx]=0xffffff;
                image[y*160+80+d+dx]=0xffffff;
            }
        }
        assertNull(t.lanes(0,image,.78f));
        assertNull(t.lanes(250,image,.78f));
        float[] lanes=t.lanes(500,image,.78f);
        assertNotNull(lanes);
        assertTrue(lanes[3]<.25f && lanes[4]>.75f);
        assertNull(t.lanes(1800,image,.78f));
        Arrays.fill(image,0xffffff);
        for(int i=0;i<5;i++) assertNull(t.lanes(2000+250*i,image,.78f));
    }
    @Test public void noGhostsOrDuplicateAssignments() {
        RoadTrace t=new RoadTrace();
        float[] a={.1f,.4f,.2f,.5f}, b={.7f,.3f,.8f,.6f};
        assertTrue(t.match(0,Arrays.asList(a,b)).isEmpty());
        List<RoadTrace.Track> both=t.match(250,Arrays.asList(b,a));
        assertTrue(both.size()==2 && both.get(0).id!=both.get(1).id);
        assertTrue(t.match(500,Collections.emptyList()).isEmpty());
        List<RoadTrace.Track> next=t.match(750,Arrays.asList(a,a));
        assertTrue(next.size()==1 && next.get(0).id==both.get(1).id);
        assertTrue(t.match(1800,Collections.singletonList(a)).isEmpty());
    }
}
