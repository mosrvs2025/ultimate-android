import numpy as np,json,wave
src=open('music.py').read().split("# heartbeat")[0].split("kicks=[]")[0];exec(src.replace("D=23","D=18"))
v=lambda n:np.load(f'v_pip_{n}.npy')
TL=[('please',.04,"PLEASE don't throw me"),('live',1.24,"I live in this phone"),('jobs',2.22,"I set your reminders. I find your parking spot."),('grudge',4.5,"and I hold GRUDGES"),('so',5.75,"so whatever you do, do NOT"),('whoa',7.05,"WHOOOA"),('ow',8.75,"ow."),('fun',9.75,"okay. that was kinda FUN"),('again',11.3,"do it AGAIN!"),('cue',12.05,"now I'm the CUE BALL"),('hoop',13.05,"now I'm a BASKETBALL"),('tickle',14.05,"ooh! that TICKLES"),('more',15.2,"okay fine. ONE more throw"),('but',16.7,"but")]
END=17.3;vo=np.zeros(len(L));out=[]
for n,t,txt in TL:
    x=v(n)
    if n=='whoa': # falls in pitch like something flying past
        k=np.linspace(0,1,int(len(x)*1.15));x=np.interp((k+.12*np.sin(k*np.pi))/1.0*(len(x)-1),np.arange(len(x)),x)
    i=int(t*R);vo[i:i+len(x)]+=x;e=[float(np.sqrt(np.mean(x[j:j+1470]**2))) for j in range(0,len(x),1470)];m=max(e);out.append(dict(n=n,t=t,d=len(x)/R,txt=txt,env=[round(q/m,2) for q in e]))
json.dump(dict(end=END,lines=out),open('tl.json','w'))
for o in out:print(o['n'],o['t'],round(o['t']+o['d'],2))
# sneaky plucks, stop dead on "grudges"
for b in range(0,11):
    t=b*.41;put(bell([57,60,64,60,63,60][b%6],.4),t,.13);put(saw([45,45,41,41][b//3%4]-12,.2,300)*np.exp(-T(.2)*12),t,.4)
def slide(a,b,d):t=T(d);f=a*(b/a)**(t/d);return np.sin(2*np.pi*np.cumsum(f)/R)*np.sin(np.pi*t/d)
def wh(d,up=True):t=T(d);n=rng.standard_normal(len(t));e=(t/d)**2.5 if up else np.exp(-t*4);return (lp(n,6000)-lp(n,500))*e
t=T(1.6);boom=np.sin(2*np.pi*(38*t+60*(1-np.exp(-t*9))/9))*np.exp(-t*2.6)
put(boom,4.5,.45);put(slide(160,560,1.15),5.85,.13);put(wh(1.2),5.85,.16)
for q in(2.75,3.75):put(bell(81,.5),q,.16);put(bell(88,.5),q+.08,.14)
put(wh(.7,False),7.03,.4)
for q in(7.27,7.5,7.72):put(kick(),q,.7);put(slide(300,700,.12),q,.25)
SP=7.98;put(boom,SP,1.2);put(wh(1.1,False),SP,.55);g=rng.standard_normal(int(.9*R));put(lp(g,900)*np.exp(-T(.9)*6)*(1+.8*np.sin(2*np.pi*23*T(.9))),SP+.02,.95)
for k in range(9):put(bell(96+int(rng.integers(0,9)),.35),SP+.05+k*.045,.07,(-1)**k*.6)
put(slide(520,170,1.0),8.7,.1);put(bell(76,.4),9.62,.16);put(slide(200,700,.18),11.12,.25)
kicks=[]
put(wh(.6),11.4,.3);put(boom,12,.8)
for b in range(24,33):
    t=b*.5;c=ch[(b//2)%4];put(kick(),t,.85);kicks.append(t)
    if b%2:put(clap(),t,.4)
    put(hat(),t,.12,.3);put(hat(),t+.25,.22,-.3);chord(c[1],t,.5,.17,2600)
    for h in(0,.125,.25,.375):x=saw(c[0]-12+(12 if h==.375 else 0),.12,420,(0,.05));put(x*np.exp(-T(.12)*9),t+h,.5 if h else .2)
    for j in range(4):put(bell((c[1]+[c[1][0]+12])[(b*4+j)*3%5]+12,.6),t+j*.125,.09,(-1)**j*.5)
z=T(1.0);zap=(rng.random(len(z)//441+1)>.45).repeat(441)[:len(z)]*lp(rng.standard_normal(len(z)),4500);put(zap*np.exp(-z*1.5),14.0,.25)
put(slide(700,200,.3),16.5,.18)
duck=np.ones(len(L))
for k in kicks:i=int(k*R);e=1-.55*np.exp(-T(.4)*9);duck[i:i+len(e)]*=e
o=np.stack([L,Rr])+pad*duck
env=np.convolve(np.abs(vo),np.ones(3000)/3000,'same');o=o*(1-.62*np.clip(env*12,0,1))*.62
o=o+vo*1.9;d=int(.09*R);w=np.zeros_like(o);w[:,d:]=vo[:-d]*.10;o+=w
o=o[:,:int(END*R)];o=np.tanh(o*1.05);o/=np.abs(o).max()/.92;f=int(.03*R);o[:,-f:]*=np.linspace(1,0,f)
q=wave.open('short.wav','wb');q.setnchannels(2);q.setsampwidth(2);q.setframerate(R);q.writeframes((o.T*32767).astype('<i2').tobytes())
