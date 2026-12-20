import subprocess as sp, time,re,xml.etree.ElementTree as ET
def adb(*ops):
 return sp.check_output(['adb',*map(str,ops)],timeout=20)
def shell(*ops):
 return adb('shell',*ops).decode()
def tool(index, parts=6):
 # Find the first teal key in the keyboard below the activity on the 320dp test screen.
 data=adb('exec-out','screencap')
 import struct
 w,h=struct.unpack_from('<II',data)
 pix=data[-w*h*4:]
 for y in range(int(h*.32),int(h*.80)):
  line=pix[4*y*w:4*(y+1)*w]
  hits=sum(1 for r,g,b in zip(line[0::4],line[1::4],line[2::4]) if r<32 and 110<=g<=147 and 99<=b<=139)
  if hits>w*.09:
   print('toolbar',index,y)
   shell('input','tap',int((index+.5)*w/parts),y+30)
   time.sleep(.7)
   return
 raise AssertionError('keyboard toolbar missing')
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
tool(4)
time.sleep(1)
shot('voice')
tool(2,4)
time.sleep(2)
tool(2)
shot('ink')
shell('input','swipe',150,524,480,524,240)
time.sleep(3)
tool(5)
shot('hidden')
shell('input','swipe',310,740,310,470,350)
time.sleep(.6)
click('运行日记')
shot('diary')
click('复制全部')
click('下载全部')
time.sleep(1)
print(shell('ls','/sdcard/Download'))
assert 'Yanchuan-' in shell('ls','/sdcard/Download')
log=shell('cat','/sdcard/Download/Yanchuan-*.txt')
print(log)
assert '手写识别' in log and '麦克风就绪' in log and '收起键盘' in log and '流式模型就绪' in log
