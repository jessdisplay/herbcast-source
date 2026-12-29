import subprocess,json,os,time,shutil
D='/home/claude/test/'; S=D+'chksrv.py'
y=subprocess.Popen(['python3','chksrv.py'],cwd=D); time.sleep(1); B='http://localhost:8395'
c=[{'id':'d%d'%i,'name':'x','logo':'','url':f'{B}/good/{i}/m.m3u8'} for i in range(4)]+[{'id':'gone','name':'x','logo':'','url':B+'/gone/m.m3u8'}]+[{'id':'yt%d'%i,'name':'x','logo':'','yt':'UC'+'a'*22} for i in range(4)]
json.dump([{'name':'A','items':c}],open(D+'chk.json','w')); shutil.rmtree(D+'jc24',ignore_errors=True); os.makedirs(D+'jc24'); json.dump(['yt1'],open(D+'jc24/off.json','w'))
j=subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc24'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,cwd=D,env={**os.environ,'ADBPORT':'5599','CHK':'1','YT':'http://localhost:1/'})
time.sleep(5); print('YouTube down, hidden:',open(D+'jc24/off.json').read()); j.kill(); y.kill()
