import os,json,re,sys,numpy as np,onnxruntime as ort,wave,subprocess
W=os.environ['REPO']+'/app/src/';kt=open(W+'main/java/app/ultimate/voice/say/Sounds.kt').read()
vocab={p[0]:int(p[1:]) for p in re.search(r'\(";1 (.+?)"\.split',kt).group(1).split(' ')}|{';':1,' ':16}
s=ort.InferenceSession('kokoro.onnx')
V={v['id']:v for v in json.load(open(W+'speech/assets/voice/voices.json'))}
L=[('hey','hˈA! lˈɛt mˌi ˈWt!',.95),('back','ˌOkˈA. stˈænd bˈæk.',1.0),('whoa','wˈOː!',.75),
('hi','hˈI! ˌIm ˈælfi.',.92),('live','ˌI lˈɪv ɪn jʊɹ fˈOn.',.98),('bored','ænd ˌI ɡɑt bˈɔɹd.',.88),
('bowl','sˌO ˌI tˈɜɹnd jʊɹ ˈæps ˌɪntu bˈOlɪŋ!',1.05),('strike','stɹˈIk!',.85),
('throw','θɹˈO mˌi hˈɑɹd ɪnˈʌf,',1.0),('pop','ænd ˌI pˈɑp ˈʌp ɪn jʊɹ ˈʌðəɹ fˈOn!',1.08),
('big','vˈɪdiO tˈu bˈɪɡ tə sˈɛnd?',1.0),('squish','skwˈɪʃ!',.8),('fits','nˈW ɪt fˈɪts.',.95),
('save','sˈA, sˈAv ðɪs mˈOmᵊnt.',.9),('keep','ænd ˌIl kˈip ɪt fɔɹ ju.',.86),
('fifty','mˈɔɹ ðɐn fˈɪfti tˈulz!',1.05),('one','wˈʌn ˈæp!',.95),('me','ænd mˈi!',.9),
('noads','nˈO ˈædz.',.95),('noacc','nˈO əkˈWnts.',.98),('free','fɹˈi!',.85),
('night','ˌOkˈA. ɡˌʊdnˈIt.',.78),('psst','psst! hˈA.',.9)]
v=V['pip'];st=np.fromfile(W+'speech/assets/voice/pip.voice','<f2').reshape(-1,256).astype(np.float32);al=[]
for n,p,sp in L:
    miss=[c for c in p if c not in vocab];ids=[vocab[c] for c in p if c in vocab]
    a=s.run(None,{'input_ids':np.array([[0,*ids,0]],np.int64),'style':st[len(ids)][None],'speed':np.array([v['speed']*sp],np.float32)})[0].reshape(-1)
    e=np.flatnonzero(abs(a)>.008);a=a[max(0,e[0]-200):e[-1]+1200];a=a*min(.14/np.sqrt(np.mean(a[abs(a)>.02]**2)),.95/abs(a).max())
    r=int(24000*v['pitch']);x=np.interp(np.arange(int(len(a)*44100/r))*r/44100,np.arange(len(a)),a);np.save(f'v_{n}.npy',x);al+=[x,np.zeros(22050)]
    print(n,round(len(x)/44100,2),miss)
b=np.concatenate(al);w=wave.open('all.wav','wb');w.setnchannels(1);w.setsampwidth(2);w.setframerate(44100);w.writeframes((b*32000).astype('<i2').tobytes());w.close()
from faster_whisper import WhisperModel
m=WhisperModel('small.en',device='cpu',compute_type='int8')
b=subprocess.run(['ffmpeg','-v','error','-i','all.wav','-ar','16000','-f','f32le','-'],capture_output=True).stdout
for q in m.transcribe(np.frombuffer(b,np.float32).copy())[0]:print(round(q.start,1),q.text)
