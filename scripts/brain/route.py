import sys,time,re,resource
import litert_lm as L
L.set_min_log_severity(L.LogSeverity.ERROR)
SYS="""You turn what a person says to their phone into one command, or into CHAT. People hint instead of ordering. Reply with one line only.
Commands: play <what>; pause; next song; volume up; volume down; take me to <place>; open <app>; call <person>; remind me to <what> at <time>; set a timer for <time>; wake me at <time>; note <text>; turn on flashlight; turn off flashlight; record my screen; goodnight; where did I park; what's my battery; how did I sleep; how many steps today; who needs me
CHAT is for questions about the world, ideas, writing, math, feelings, advice, news, weather, and anything no command fits."""
EX=[("turn it up, this is my song","volume up"),("my ears hurt from this","volume down"),("it's pitch black in this garage","turn on flashlight"),("tell me a joke","CHAT"),("I need to be at Walmart","take me to Walmart"),("eggs, 6 minutes","set a timer for 6 minutes"),("get me up at 5:30","wake me at 5:30"),("I'm so sad today","CHAT"),("nah, not this song","next song"),("silence please","pause"),("I forgot where I left the truck","where did I park"),("how far is the moon","CHAT"),("ring my brother","call my brother"),("write down milk and bread","note milk and bread"),("ok I'm going to sleep","goodnight"),("send my wife 50 bucks","CHAT"),("how active was I","how many steps today"),("did I miss anything","who needs me"),("make sure I go to the dentist at 3","remind me to go to the dentist at 3"),("write a poem about rain","CHAT")]
HIST=[m for a,b in EX for m in ({"role":"user","content":a},{"role":"assistant","content":b})]
DOS=[("it's way too loud in here","volume down"),("I can't see anything under the couch","flashlight"),("man I'm so hungry, get me to the nearest taco bell","take me to"),("don't let me forget to grab the laundry at 6","remind me"),("put on something by Drake","play"),("I should be up by 7 tomorrow","wake me"),("skip this one","next song"),("pasta needs 9 minutes","timer"),("hit up mom for me","call"),("where the heck is my car","where did i park"),("I'm beat, heading to bed","goodnight"),("did I walk much today?","steps"),("anybody trying to reach me?","who needs me"),("jot this down: the wifi guy comes friday","note"),("shut the music off","pause"),("crank it","volume up"),("ok you can kill the light now","turn off flashlight"),("how much juice do I have left","battery"),("get me home","home"),("pull up youtube","open youtube"),("was last night a good sleep?","sleep"),("I wanna show someone what I do on this screen, record it","record my screen")]
CHAT=["hey what's up","I had a rough day at work, my boss yelled at me","why is the sky blue?","give me a wild idea for a music video","what's 17 times 24?","who won the game last night?","what should I cook with eggs, rice and spinach?","do you ever get lonely in there?","write me a two line rap about sweeping floors","what did I tell you my dog's name was?","can you transfer 200 dollars to my friend?","is it gonna rain tomorrow?","I love that song by Drake","my mom called me yesterday and we argued","what is a good time to wake up?","my battery idea for the science fair","who invented the timer?","I walked so much today my feet hurt","are you mad at me","good morning"]
f=sys.argv[1]; t=time.time()
with L.Engine(f,backend=L.Backend.CPU(),max_num_tokens=2048,cache_dir='cache') as e:
    print(f,'load',round(time.time()-t,1))
    def ask(q,hist=None):
        with e.create_conversation(system_message=SYS,sampler_config=L.SamplerConfig(top_k=1,top_p=.9,temperature=.01,seed=1),thinking_config=None,max_output_tokens=32,messages=HIST,**({'extra_context':{'enable_thinking':False}})) as c:
            t=time.time(); r=c.send_message(q); d=time.time()-t
            return ''.join(x.get('text','') for x in r['content']) if isinstance(r,dict) else str(r),d
    ok=0;tt=0
    for q,w in DOS:
        a,d=ask(q); tt+=d; good=a.strip().lower().find('chat')<0 and w in a.lower(); ok+=good; print('OK ' if good else 'BAD',q,'->',a.strip()[:140].replace('\n',' / '))
    fp=0
    for q in CHAT:
        a,d=ask(q); tt+=d; fp+=a.strip()!='CHAT'; print('CHAT',q,'->',a.strip()[:330].replace('\n',' / '))
    print('SCORE',ok,'/',len(DOS),'false actions',fp,'mean s',round(tt/42,1),'peak MB',resource.getrusage(resource.RUSAGE_SELF).ru_maxrss//1024)
