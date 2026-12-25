"""Summarize the six synthetic A024 FrameTimeline exports alongside this script."""
from pathlib import Path
import collections
import csv
import json
import math
import statistics as st

lab = Path(__file__).parent

def inspect(tag):
 j=json.loads((lab/(tag+'.json')).read_text())
 m=j['m']
 def ts(k):return [a['t'] for a in m if a['name']==k]
 def starts(k):return [a for a in m if a['name'].startswith(k)]
 def times(k):return [a['t'] for a in starts(k)]
 def present(k,l,h):
  for a in m:
   if l<=a['t']<h and a['name']==k:
    f=[f for f in j['frames'] if f['pid']==a['pid'] and f['token']==a['token']]
    if len(f)!=1:continue
    f=f[0];valid=['On-time Present','Early Present','Late Present']
    if f['typ'] in valid and f['sftyp'] in valid and f['app'] and f['sf'] and f['sf']>=f['app']:return f['sf']
  return None
 def diff(y,x):return round((y-x)*1e-6,3) if y is not None and x is not None else ''
 end=ts('end')[0]
 sd=times('sendD');su=times('sendU')
 short='short' in tag.lower()
 aero=not tag.startswith('gb')
 length=len(sd)
 assert len(su)==length
 edit=times('edit/')
 if len(edit)!=length:print(tag,'unexpected edits',len(edit),length);return []
 rows=[]
 for i,d in enumerate(sd):
  u=su[i]
  e=edit[i]
  text=present('text/'+str(i+1),e,end)
  r=dict(run=tag,n=i+1,send_gap=diff(d,sd[i-1]) if i else '',send_up_text=diff(text,u) if short else '',edit_to_sf=diff(text,e),text_after_start=diff(text,sd[0]),edit_after_start=diff(e,sd[0]))
  D=times('D')[i] if aero else None
  r.update(dispatch=diff(D,d),on=diff(times('on')[i],D) if aero else '',tick=diff(ts('tick')[i],D) if aero and len(ts('tick'))==length else '')
  if aero and short:
   U=times('U')[i];stop=times('D')[i+1] if i+1<length else end
   press=present('bed/1',D,stop)
   clear=present('bed/0',max(U,next((a['t'] for a in starts('bed/1') if D<=a['t']<stop),U)),stop)
   r.update(hold=diff(U,D),no_draw=int(not any(D<=a<stop for a in ts('bed/1'))),press=diff(press,D),send_press=diff(press,d),after_up=int(press>U) if press else '',clear=diff(clear,U),send_clear=diff(clear,u))
  rows.append(r)
 def pq(k):
  v=sorted(r[k] for r in rows if k in r and r[k]!='')
  if not v:return '-'
  return (len(v),round(st.median(v),2),round(v[math.ceil(len(v)*.95)-1],2))
 print(tag,len(rows),'draw misses',sum(r['no_draw'] for r in rows) if aero and short else '-', 'after up',sum(r['after_up']==1 for r in rows) if aero and short else '-','final',rows[-1]['text_after_start'],'ticks',len(ts('tick')))
 print({k:pq(k) for k in ['send_up_text','dispatch','on','tick','press','send_press','clear','send_clear','edit_to_sf']})
 return rows

from perfetto.trace_processor import TraceProcessor
import re
def split(tag):
 j=json.loads((lab/(tag+'.json')).read_text());m=j['m']
 tp=TraceProcessor(trace=str(lab/(tag+'.pftrace')))
 def q(sql):return list(tp.query(sql))
 start=q("select ts from slice where name='AR:start' limit 1")[0].ts
 offset=round(st.median(x.d for x in q("select ts-clock_value d from clock_snapshot where clock_name='MONOTONIC'")))
 events=q(f"""select s.ts-{start} t,(select a.ts-{start} from ancestor_slice(s.id) a where a.name glob 'deliverInputEvent*' limit 1) delivery, (select a.name from ancestor_slice(s.id) a where a.name glob 'deliverInputEvent*' limit 1) event from slice s where s.name in ('AR:D0','AR:U0') and s.ts between {start} and {start+m[-1]['t']} order by s.ts""")
 tp.close()
 def ts(k):return [a['t'] for a in m if a['name']==k]
 info={x.t:(int(re.search(r'eventTimeNano=(\d+)',x.event)[1])+offset-start,x.delivery) for x in events if x.event}
 out=[]
 for i,(D,U) in enumerate(zip(ts('D0'),ts('U0'))):
  d,a=info[D];u,b=info[U]
  out.append(dict(event_hold=(u-d)/1e6,send_delivery=(a-ts('sendD0')[i])/1e6,delivery_ctrl=(D-a)/1e6,event_haptic_return=(ts('tick')[i]-d)/1e6))
 for k in out[0]:
  vs=sorted(x[k] for x in out);print(tag,k,st.median(vs),vs[math.ceil(len(vs)*.95)-1])
 return out

rows=[]
for t in ['cmpCshort','dirCshort','gbCshort','cmpCroll','dirCroll','gbCroll']:
 r=inspect(t)
 if t in ('cmpCshort','dirCshort'):
  for x,y in zip(r,split(t),strict=True): x.update(y)
  print(collections.Counter((x['event_hold'],x['no_draw']) for x in r))
  print('ctrl hold',[(x['event_hold'],x['hold']) for x in r if x['no_draw']])
 rows+=r
dest=lab
dest.mkdir(exist_ok=True,parents=True)
with (dest/'contacts.csv').open('w',newline='') as f:
 w=csv.DictWriter(f,fieldnames=list(rows[0]),lineterminator='\n')
 w.writeheader();w.writerows(rows)
