import json,re,numpy as np,onnxruntime as ort,wave,subprocess
W='app/src/';kt=open(W+'main/java/app/ultimate/voice/say/Sounds.kt').read()
vocab={p[0]:int(p[1:]) for p in re.search(r'\(";1 (.+?)"\.split',kt).group(1).split(' ')}|{';':1,' ':16}
o=ort.SessionOptions();o.intra_op_num_threads=2;s=ort.InferenceSession('kokoro.onnx',o)
V={v['id']:v for v in json.load(open(W+'speech/assets/voice/voices.json'))}
L=[('please','plˈiz, dˈOnt θɹˈO mˌi.',.92),('live','ˌI lˈɪv ɪn ðɪs fˈOn.',1),('jobs','ˌI sˈɛt jʊɹ ɹəmˈIndəɹz. ˌI fˈInd jʊɹ pˈɑɹkɪŋ spˌɑt.',1.08),('grudge','ænd ˌI hˈOld ɡɹˈʌʤəz.',.9),
('so','sˌO wʌtˈɛvəɹ ju dˈu, dˈu nˌɑt—',1.05),('whoa','wˈOː!',.75),('ow','ˈW.',.7),('fun','ˌOkˈA. ðˈæt wʌz kˈIndə fˈʌn.',.9),('again','dˈu ɪt əɡˈɛn!',1),
('cue','nˈW ˌIm ðə kjˈu bˌɔl!',1.08),('hoop','nˈW ˌIm ə bˈæskətbˌɔl!',1.08),('tickle','ˈuː! ðˈæt tˈɪkᵊlz!',.95),('more','ˌOkˈA, fˈIn. wˈʌn mˈɔɹ θɹˈO.',1),('but','bˈʌt,',.9)]
for vid in('littlepuck','pip'):
    v=V[vid];st=np.fromfile(W+f'speech/assets/voice/{vid}.voice','<f2').reshape(-1,256).astype(np.float32);al=[]
    for n,p,sp in L:
        miss=[c for c in p if c not in vocab];ids=[vocab[c] for c in p if c in vocab]
        a=s.run(None,{'input_ids':np.array([[0,*ids,0]],np.int64),'style':st[len(ids)][None],'speed':np.array([v['speed']*sp],np.float32)})[0].reshape(-1)
        e=np.flatnonzero(abs(a)>.008);a=a[max(0,e[0]-200):e[-1]+1200];a=a*min(.14/np.sqrt(np.mean(a[abs(a)>.02]**2)),.95/abs(a).max())
        r=int(24000*v['pitch']);x=np.interp(np.arange(int(len(a)*44100/r))*r/44100,np.arange(len(a)),a);np.save(f'v_{vid}_{n}.npy',x);al+=[x,np.zeros(22050)]
        if vid=='littlepuck':print(n,round(len(x)/44100,2),miss)
    w=wave.open(f'{vid}.wav','wb');w.setnchannels(1);w.setsampwidth(2);w.setframerate(44100);w.writeframes((np.concatenate(al)*32000).astype('<i2').tobytes());w.close()
import sys
if '--check' not in sys.argv:raise SystemExit # listening back to it needs faster_whisper
from faster_whisper import WhisperModel
m=WhisperModel('small.en',device='cpu',compute_type='int8',cpu_threads=2)
for vid in('littlepuck','pip'):
    b=subprocess.run(['ffmpeg','-v','error','-i',vid+'.wav','-ar','16000','-f','f32le','-'],capture_output=True).stdout
    print(vid,' '.join(q.text for q in m.transcribe(np.frombuffer(b,np.float32).copy())[0]))
