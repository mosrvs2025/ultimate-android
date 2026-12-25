import numpy as np,wave
R=44100;D=23;N=R*D;L=np.zeros(N+R*3);Rr=L.copy();rng=np.random.default_rng(4)
def put(x,t,g=1,p=0):
    i=int(t*R);n=min(len(x),len(L)-i);L[i:i+n]+=x[:n]*g*min(1,1-p);Rr[i:i+n]+=x[:n]*g*min(1,1+p)
T=lambda d:np.arange(int(d*R))/R
hz=lambda m:440*2**((m-69)/12)
def lp(x,fc):
    f=np.fft.rfft(x);q=np.fft.rfftfreq(len(x),1/R);return np.fft.irfft(f/np.sqrt(1+(q/fc)**6),len(x))
def saw(m,d,fc,det=(-.12,0,.11)):
    t=T(d);return lp(sum(2*((t*hz(m+a)+k*.31)%1)-1 for k,a in enumerate(det))/len(det),fc)
def kick():t=T(.42);return np.sin(2*np.pi*(46*t+34*(1-np.exp(-t*26))/8.))*np.exp(-t*8)+.25*rng.standard_normal(len(t))*np.exp(-t*220)
def clap():t=T(.3);n=rng.standard_normal(len(t));return (n-lp(n,1100))*np.exp(-t*17)
def hat(d=30):t=T(.13);n=rng.standard_normal(len(t));return (n-lp(n,7000))*np.exp(-t*d)
def bell(m,d=.9):t=T(d);f=hz(m);return (np.sin(2*np.pi*f*t+1.6*np.exp(-t*7)*np.sin(4*np.pi*f*t)))*np.exp(-t*5)
pad=np.zeros((2,len(L)));ch=[(45,[57,60,64,71]),(41,[57,60,65,67]),(48,[55,60,64,67]),(43,[55,59,62,69])]
def chord(notes,t,d,g,fc):
    for k,m in enumerate(notes):
        x=saw(m,d,fc);e=np.minimum(1,np.minimum(T(d)/.12,(d-T(d))/.2));x=x[:len(e)]*e*g;i=int(t*R);p=(k-1.5)*.25;pad[0,i:i+len(x)]+=x*(1-p);pad[1,i:i+len(x)]+=x*(1+p)
kicks=[]
for b in range(46):
    t=b*.5;c=ch[(b//4)%4]
    if b%4==0 and t<22:chord(c[1],t,2.0 if t<21 else 2,.16 if t>=2.5 else .09,2200 if t>=2.5 else 700)
    if 2.5<=t<5.5 or 6.5<=t<19.5: put(kick(),t,.85);kicks.append(t)
    if 6.5<=t<19.5:
        if b%2:put(clap(),t,.34)
        for h in(0,.25):put(hat(),t+h,.12 if h==0 else .2,.3)
        for h in(0,.125,.25,.375):
            x=saw(c[0]-12+(12 if h==.375 else 0),.12,420,(0,.05));put(x*np.exp(-T(.12)*9),t+h,.5 if h else .2)
    if 2.5<=t<21.5:
        ns=c[1]+[c[1][0]+12,c[1][2]+12]
        for j in range(4):
            if t<6.5 and j%2 and t>5.4: continue
            put(bell(ns[(b*4+j)*5%6]+12,.7),t+j*.125,.10,(-1)**j*.5)
# heartbeat, blink, hops
for t in(.05,.32,1.25,1.52):put(kick(),t,.6)
for t,m in((.55,76),(1.2,83)):put(bell(m,.5),t,.16)
def slide(a,b,d):t=T(d);f=a*(b/a)**(t/d);return np.sin(2*np.pi*np.cumsum(f)/R)*np.sin(np.pi*t/d)
for k in range(2):put(slide(180,520,.2),2.5+.5+(np.pi/2+k*np.pi)/4.4,.3)
put(slide(1200,240,.65),5.75,.16)
def wh(d,up=True):
    t=T(d);n=rng.standard_normal(len(t));e=(t/d)**2.5 if up else np.exp(-t*4);return (lp(n,6000)-lp(n,500))*e
for c in(5.5,11,13.5,16.5,19.5):put(wh(.5),c-.5,.16)
put(wh(.8),5.65,.3)
t=T(1.6);boom=np.sin(2*np.pi*(38*t+60*(1-np.exp(-t*9))/9))*np.exp(-t*2.6);put(boom,6.45,1.15);put(wh(1.1,False),6.45,.5)
g=rng.standard_normal(int(.9*R));sq=lp(g,900)*np.exp(-T(.9)*6)*(1+.8*np.sin(2*np.pi*23*T(.9)));put(sq,6.47,.9)
put(boom,19.5,.7)
z=T(2.2);zap=(rng.random(len(z)//441+1)>.45).repeat(441)[:len(z)]*lp(rng.standard_normal(len(z)),4500)*np.sign(np.sin(2*np.pi*120*z));put(zap*np.exp(-z*1.1),11.25,.2)
for q in(14.0,14.7,15.4,16.1):put(bell(88,.8),q,.2,.4)
for k,m in enumerate((69,72,76,81,84)):put(bell(m,1.8),19.55+k*.125,.28,(-1)**k*.4)
duck=np.ones(len(L))
for k in kicks+[6.45]:i=int(k*R);e=1-.6*np.exp(-T(.4)*9);duck[i:i+len(e)]*=e
o=np.stack([L,Rr])+pad*duck
for d,g in((.375,.2),(.75,.09)):n=int(d*R);w=np.stack([o[1],o[0]]);o[:,n:]+=w[:,:-n]*g*.5
o=o[:,:N];o=np.tanh(o*1.15);o/=np.abs(o).max()/.92;f=int(.9*R);o[:,-f:]*=np.linspace(1,0,f)**1.5
wave_=wave.open('music.wav','wb');wave_.setnchannels(2);wave_.setsampwidth(2);wave_.setframerate(R);wave_.writeframes((o.T*32767).astype('<i2').tobytes())
