import json,math,re
from pypinyin import lazy_pinyin
words={}
for l in open('dict.txt'):
 w,n,*_=l.split()
 if re.fullmatch('[一-龥]{1,5}',w) and (len(w)==1 or int(n)>=25):words[w]=int(n)
for w in '你好 谢谢 我们 微信 输入法 言川 晚安 明天 今天 早上好 没关系 对不起 再见 可以 好的 收到 在吗'.split():words[w]=1000000
with open('words','w') as f:
 for w in sorted(words,key=words.get,reverse=True):
  print(''.join(lazy_pinyin(w)),w,file=f)
with open('ink','wb') as f:
 for line in sorted(map(json.loads,open('graphics.txt')),key=lambda x:-words.get(x['character'],0)):
  w=line['character'];m=line['medians']
  if not '一'<=w<='龥' or not m:continue
  x,y=zip(*sum(m,[]));s=max(max(x)-min(x),max(y)-min(y),1)
  f.write(w.encode('utf-16-be')+bytes([len(m)]))
  for a in m:
   d=[0]
   for p,q in zip(a,a[1:]):d.append(d[-1]+math.dist(p,q))
   for i in range(6):
    t=i*d[-1]/5;j=next((k for k in range(1,len(d)) if d[k]>=t),len(d)-1)
    u=(t-d[j-1])/max(.001,d[j]-d[j-1])
    for k,b in enumerate((x,y)):
     v=a[j-1][k]*(1-u)+a[j][k]*u
     f.write(bytes([round(100+(-1)**k*180*(v-(max(b)+min(b))/2)/s)]))
