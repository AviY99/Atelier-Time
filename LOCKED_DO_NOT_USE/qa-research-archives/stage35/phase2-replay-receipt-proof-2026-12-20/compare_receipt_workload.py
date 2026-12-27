import zipfile, collections
def parse(raw):
 a=raw.decode().strip().split('|')
 assert (len(a)-4)%9==0, len(a)
 return tuple(a[:2]), [tuple(a[i+1:i+9]) for i in range(4,len(a),9)], a[3]
for h in [3,6,9,10,12]:
 with zipfile.ZipFile(f'phase2-evidence/phase2-preserve-grouped-{h}h.zip') as old,zipfile.ZipFile(f'phase2-evidence/phase2-replay-receipt-workload-{h}h.zip') as new:
  fs=sorted(n for n in old.namelist() if '/preview-' in n)
  assert set(fs)==set(n for n in new.namelist() if '/preview-' in n)
  exact=ordered=sets=details=0
  for n in fs:
   a,b=old.read(n),new.read(n)
   x,y=parse(a),parse(b)
   exact+=a==b
   ordered+=x[:2]==y[:2]
   sets+=(x[0]==y[0] and collections.Counter(x[1])==collections.Counter(y[1]))
   details+=x[2]==y[2]
   if x[:2]!=y[:2]:
    print('DIFF',n, 'outcome',x[0],y[0], 'counts',len(x[1]),len(y[1]),'set',collections.Counter(x[1])==collections.Counter(y[1]))
  print(h,'h:',len(fs),'exact',exact,'ordered',ordered,'set',sets,'detail',details)
  lines=new.read('evidence/workload.log').decode().splitlines()
  for l in lines:
   if 'summary' in l.lower() or 'assertions=' in l.lower(): print(l[:300])
