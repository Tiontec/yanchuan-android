import subprocess as sp, time,re,xml.etree.ElementTree as ET
def adb(*ops):
 return sp.check_output(['adb',*map(str,ops)],timeout=20)
def shell(*ops):
 return adb('shell',*ops).decode()
def click(word):
 for i in range(3):
  xml=adb('exec-out','uiautomator','dump','/dev/tty').decode()
  if '</hierarchy>' not in xml:continue
  root=ET.fromstring(xml[:xml.index('</hierarchy>')+12])
  for node in root.iter('node'):
   if word in node.get('text') or word in node.get('content-desc'):
    a,b,x,y=map(int,re.findall(r'\d+',node.get('bounds')))
    print('tap',word,a,b,x,y)
    shell('input','tap',(a+x)//2,(b+y)//2)
    time.sleep(.6)
    return
  time.sleep(.5)
 raise AssertionError((word,xml[:15000]))
def shot(name):
 open('build/'+name+'.png','wb').write(adb('exec-out','screencap','-p'))
app='com.tiontec.yanchuan'
shell('wm','size','640x930')
shell('wm','density','320')
shell('pm','grant',app,'android.permission.RECORD_AUDIO')
shell('ime','enable',app+'/.Keyboard')
shell('ime','set',app+'/.Keyboard')
shell('am','start','-W','-n',app+'/.Home')
time.sleep(1)
shot('home')
click('点这里')
shot('keyboard')
click('语音')
time.sleep(1)
shot('voice')
click('完成')
time.sleep(2)
click('手写')
shot('ink')
click('收起')
shot('hidden')
click('运行日记')
shot('diary')
click('复制全部')
click('下载全部')
time.sleep(1)
print(shell('ls','/sdcard/Download'))
assert 'Yanchuan-' in shell('ls','/sdcard/Download')
log=shell('cat','/sdcard/Download/Yanchuan-*.txt')
print(log)
assert '麦克风就绪' in log and '收起键盘' in log and '流式模型就绪' in log
