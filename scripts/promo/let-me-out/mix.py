import os,numpy as np,json,wave
P=os.environ['REPO']+'/scripts/promo/'
src=open(P+'music.py').read().split("# heartbeat")[0].split("kicks=[]")[0].split("for b in range")[0];exec(src.replace("D=23","D=33"))
v=lambda n:np.load(f'v_{n}.npy');END=30.5
TL=[('hey',.55,"Hey! Let me OUT!"),('back',1.5,"okay. stand back"),('whoa',3.04,"WHOOOA"),('hi',4.15,"Hi! I'm ALFIE"),('live',5.1,"I live in your phone"),('bored',6.2,"and I got BORED"),
('bowl',7.55,"so I turned your apps into BOWLING"),('strike',9.3,"STRIKE!"),('throw',10.0,"Throw me hard enough"),('pop',11.05,"and I pop up in your OTHER phone!"),
('big',12.55,"Video TOO BIG to send?"),('squish',13.75,"SQUISH!"),('fits',14.6,"now it fits"),('save',15.75,"Say, “save this moment”"),('keep',17.0,"and I'll keep it for you"),
('fifty',18.65,"More than FIFTY tools"),('one',19.95,"ONE APP"),('me',20.95,"and ME!"),('noads',22.0,"NO ADS"),('noacc',23.0,"NO ACCOUNTS"),('free',24.0,"FREE"),('night',27.05,"okay. goodnight"),('psst',29.65,"psst! hey")]
vo=np.zeros(len(L));out=[]
for n,t,txt in TL:
    x=v(n)
    if n=='whoa':k=np.linspace(0,1,int(len(x)*1.35));x=np.interp((k+.12*np.sin(k*np.pi))*(len(x)-1),np.arange(len(x)),x)
    if n in('hey','back'):x=.55*x+.75*lp(x,900) # behind the glass
    if n=='psst':x=x*.7
    i=int(t*R);vo[i:i+len(x)]+=x;e=[float(np.sqrt(np.mean(x[j:j+1470]**2))) for j in range(0,len(x),1470)];m=max(e);out.append(dict(n=n,t=t,d=len(x)/R,txt=txt,env=[round(q/m,2) for q in e]))
json.dump(dict(end=END,lines=out),open('tl.json','w'))
for a,b in zip(out,out[1:]):
    if a['t']+a['d']>b['t']:print('OVERLAP',a['n'],a['t']+a['d']-b['t'])
def slide(a,b,d):t=T(d);f=a*(b/a)**(t/d);return np.sin(2*np.pi*np.cumsum(f)/R)*np.sin(np.pi*t/d)
def wh(d,up=True):t=T(d);n=rng.standard_normal(len(t));e=(t/d)**2.5 if up else np.exp(-t*4);return (lp(n,6000)-lp(n,500))*e
def sat(x,k):return np.tanh(x*k)/np.tanh(k)
t=T(2.2);boom=sat(np.sin(2*np.pi*(36*t+62*(1-np.exp(-t*9))/9))*np.exp(-t*2.2),2)
def knock(g=1):t=T(.22);return g*(np.sin(2*np.pi*(150*t+90*(1-np.exp(-t*60))/60))*np.exp(-t*30)+.35*lp(rng.standard_normal(len(t)),2500)*np.exp(-t*80))
def glass(d=1.6,n=60,sp=.5):
    o=np.zeros(int((d+1)*R));c=rng.standard_normal(int(.35*R));c=(c-lp(c,2500))*np.exp(-T(.35)*14);o[:len(c)]+=c*.8
    for _ in range(n):
        f=rng.uniform(2200,9500);a=rng.exponential(sp);a=min(a,d);q=T(.25);x=(np.sin(2*np.pi*f*q)+.6*np.sin(2*np.pi*f*1.53*q))*np.exp(-q*rng.uniform(18,45))*rng.uniform(.05,.22)*np.exp(-a*1.2);i=int(a*R);o[i:i+len(x)]+=x
    return o
def snare():t=T(.32);n=rng.standard_normal(len(t));return (n-lp(n,900))*np.exp(-t*15)*.8+np.sin(2*np.pi*190*t)*np.exp(-t*28)*.5
def clang(m):t=T(.5);return np.sin(2*np.pi*hz(m)*t)*np.exp(-t*7)
# --- opening: inside the phone
hum=T(3.1);put(np.sin(2*np.pi*55*hum)*np.minimum(1,hum/.05)*(.5+.5*np.sin(2*np.pi*.7*hum)**2),0,.22);chord([57,60,64],0,3.0,.05,500)
for q,g in((.02,1),(.2,.9),(.38,1.1)):put(knock(g),q,.9)
put(knock(1.5),2.45,1.1);put(boom[:20000],2.45,.5);put(glass(.4,12,.15),2.45,.25)
put(knock(1.7),2.72,1.1);put(boom[:12000],2.72,.6);put(glass(.4,20,.15),2.72,.35);put(wh(.45),2.55,.4)
put(boom,3.0,1.25);put(glass(1.8,110,.5),3.0,.75);put(wh(1.4,False),3.0,.55);put(slide(300,1100,.6),3.05,.12)
# light bounce while he says hi
for k,m in enumerate((69,72,76,79)):put(bell(m,.9),4.0+k*.09,.2,(-1)**k*.4)
for b in range(7):
    q=4.0+b*.5;put(saw([45,45,41,41,48,48,43][b]-12,.22,400)*np.exp(-T(.22)*11),q,.5);put(hat(),q+.25,.14)
    put(bell([69,76,72,77,72,79,74][b],.5),q+.25,.1)
put(slide(420,120,.7),6.35,.14);put(wh(.7),6.8,.45)
for k in range(8):put(snare(),7.0+k*.0625,.06+.03*k)
kicks=[]
def groove(a,b,lead=True,half=False,g=1):
    for i in range(int(round((b-a)/.5))):
        t=a+i*.5;c=ch[(int(round((t-7.5)/.5))//4)%4]
        if not half or i%2==0:put(kick(),t,.95*g);kicks.append(t)
        if (i%2 if not half else i%4==2):put(snare(),t,.36*g)
        put(hat(),t,.1*g,.3);put(hat(),t+.25,.22*g,-.3);put(hat(60),t+.125,.07*g);put(hat(60),t+.375,.09*g)
        if i%2==0:chord(c[1],t,1.0,.15*g,2800)
        for h,o in((0,0),(.1875,0),(.25,12),(.375,0),(.4375,12)):x=saw(c[0]-12+o,.13,520,(0,.06));put(sat(x*np.exp(-T(.13)*8),2),t+h,.4*g)
        if lead:
            for j in range(4):put(bell((c[1]+[c[1][0]+12,c[1][1]+12])[(i*4+j)*3%6]+12,.6),t+j*.125,.085*g,(-1)**j*.5)
put(boom,7.5,.9);groove(7.5,10);groove(10,12.5);groove(12.5,15.5)
# bowling
roll=lp(rng.standard_normal(int(1.7*R)),240);roll*=np.linspace(.2,1,len(roll))*(1+.5*np.sin(2*np.pi*13*T(1.7)[:len(roll)]));put(roll,7.55,1.5)
put(boom,9.25,.9)
for k in range(14):put(clang(rng.uniform(78,96)),9.25+rng.exponential(.12),.10,rng.uniform(-.7,.7));put(knock(.6),9.25+rng.exponential(.14),.6,rng.uniform(-.7,.7))
# phone to phone
put(slide(200,900,.8),10.05,.1);put(wh(.8),10.05,.3);put(glass(.7,30,.2),10.85,.4);put(boom[:30000],10.85,.7);put(wh(.5,False),10.87,.5);put(slide(1300,300,.3),10.87,.12);put(glass(.9,40,.25),11.2,.45);put(boom[:30000],11.2,.8)
# squish
put(slide(500,90,.35),13.72,.3);g_=rng.standard_normal(int(.7*R));put(lp(g_,1000)*np.exp(-T(.7)*7)*(1+.8*np.sin(2*np.pi*21*T(.7))),13.77,1.1);put(boom[:30000],13.77,.8);put(slide(300,1000,.22),14.42,.3)
for k,m in enumerate((81,88)):put(bell(m,.8),14.7+k*.09,.24)
# keepsake: half time, warm
put(wh(.5),15.0,.3);chord([53,57,60,64],15.5,1.9,.2,1500);chord([55,59,62,67],17.0,1.5,.2,1800)
for k in range(12):put(bell([77,81,84,88,86,84][k%6],1.4),15.5+k*.25,.11,(-1)**k*.6)
for q in(15.6,16.28,16.96,17.64):put(kick(),q,.55);put(kick(),q+.17,.35)
put((lambda n:(n-lp(n,3000))*np.exp(-T(.12)*40))(rng.standard_normal(int(.12*R))),16.8,.5);put(bell(93,1.4),16.82,.2)
put(wh(1.0),17.5,.55);put(slide(200,1400,.95),17.55,.07)
for k in range(8):put(snare(),18.0+k*.0625,.05+.03*k)
put(boom,18.5,1.1);groove(18.5,22,g=1.08)
put(wh(.5),19.45,.4);put(boom[:40000],19.95,.6);put(slide(250,900,.2),20.85,.25);put(bell(88,1),20.95,.2)
for q,m in((22.0,45),(23.0,41),(24.0,48)):
    put(boom,q,1.0);put(kick(),q,.9);kicks.append(q);put(snare(),q,.5);chord([m+12,m+19,m+24,m+28 if m!=45 else m+27],q,.8,.26,3200);put(wh(.3),q-.3,.3)
for q in(22.12,23.12):put(glass(.8,45,.25),q,.5)
for q in(22.5,22.75,23.5,23.75):put(kick(),q,.6)
for k,m in enumerate((72,76,79,84,88,91)):put(bell(m,1.5),24.0+k*.0833,.22,(-1)**k*.5)
put(wh(.45),24.55,.25);groove(24.5,25,lead=False,g=.6)
# end card, lullaby
for k,(m,q) in enumerate(((84,25.0),(79,25.5),(76,26.0),(72,26.5),(76,27.0),(74,27.5),(72,28.0),(67,28.5))):put(bell(m,2.0),q,.2,(-1)**k*.3)
chord([60,64,67,71],25,2.0,.17,1600);chord([53,57,60,64],27,2.2,.13,900)
put(kick(),25,.8);put(boom,25,.5);put(slide(700,160,.8),28.1,.08)
h=T(1.6);put(np.sin(2*np.pi*55*h)*np.minimum(1,h/.6),28.9,.2)
duck=np.ones(len(L))
for k in kicks:i=int(k*R);e=1-.6*np.exp(-T(.4)*9);duck[i:i+len(e)]*=e
o=np.stack([L,Rr])+pad*duck
env=np.convolve(np.abs(vo),np.ones(3500)/3500,'same');o=o*(1-.58*np.clip(env*12,0,1))*.6
d=int(.09*R);w=np.zeros_like(o);w[:,d:]=vo[:-d]*.11;o=o+vo*1.95+w
o=o[:,:int(END*R)];o=np.tanh(o*1.05);o/=np.abs(o).max()/.92;f=int(.02*R);o[:,-f:]*=np.linspace(1,0,f)
q=wave.open('mix.wav','wb');q.setnchannels(2);q.setsampwidth(2);q.setframerate(R);q.writeframes((o.T*32767).astype('<i2').tobytes())
