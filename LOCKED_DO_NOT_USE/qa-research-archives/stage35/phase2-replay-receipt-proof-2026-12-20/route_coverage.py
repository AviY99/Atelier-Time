import zipfile,re,collections,json
for kind in ['preserve-grouped','replay-receipt-workload']:
 counts=collections.Counter();peaks=collections.defaultdict(int);reqs=collections.defaultdict(set)
 for h in [3,6,9,10,12]:
  z=zipfile.ZipFile(f'phase2-evidence/phase2-{kind}-{h}h.zip');strategy=''
  for l in z.read('evidence/workload.log').decode().splitlines():
   if l.startswith('phase2 strategy='):strategy=l.split()[1]
   if l.startswith('diagnostic35') and ',preview ' in l:
    d=dict(re.findall(r'(\w+)=(\S+)',l))
    k=(d['stage'],d['status'],'manual=true' in d['case'])
    counts[k]+=int(d['calls']);peaks[k]=max(peaks[k],int(d['max_layouts']));reqs[k].add((strategy,d['case']))
 print(json.dumps({'source':kind,'rows':[{'stage':k[0],'status':k[1],'manual':k[2],'requests':len(reqs[k]),'calls':counts[k],'peak_layouts':peaks[k]} for k in sorted(counts)]}))
