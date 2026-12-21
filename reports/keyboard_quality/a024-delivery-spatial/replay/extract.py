from pathlib import Path
from perfetto.trace_processor import TraceProcessor
import sys
from collections import Counter,defaultdict
import statistics,math,re,json
lab=Path(__file__).parent
tp=TraceProcessor(trace=str(lab/(sys.argv[1]+'.pftrace')))
def q(x): return list(tp.query(x))
def show(x,limit=12):
 for a in q(x)[:limit]: print(a)
tag=sys.argv[1]
markers=q("""select s.ts ts,substr(s.name,4) ev, s.dur dur,p.name proc, p.pid pid, th.tid tid,
(select a.name from ancestor_slice(s.id) a where a.name glob 'Choreographer#doFrame [0-9]*' limit 1) token
from slice s join thread_track t on t.id=s.track_id join thread th using(utid) join process p using(upid) where s.name glob 'AR:*' order by s.ts""")
start=next(m.ts for m in markers if m.ev=='start')
end=next(m.ts for m in markers if m.ev=='end')
m=[dict(t=a.ts-start,name=a.ev,dur=a.dur,pid=a.pid,token=int(a.token.split()[1]) if a.token else 0) for a in markers if start<=a.ts<=end]
frames=q(f"""select f.ts-{start} t,f.dur dur,f.surface_frame_token token,f.display_frame_token display,f.layer_name layer,f.present_type present,f.on_time_finish ok,f.jank_type jank,f.jank_severity_type severity,f.prediction_type pred,p.pid pid,f.upid upid, p.name proc, f.jank_tag tag from actual_frame_timeline_slice f join process p using(upid)
 where f.ts between {start-50000000} and {end+80000000} and ((p.name like '%aeris.frame%' or p.pid={next(a['pid'] for a in m if a['name']=='start')}) or p.name like '%surfaceflinger') order by f.ts""")
expected={(a.pid,a.token):[a.t,a.dur] for a in q(f"""select f.ts-{start} t,f.dur dur,f.surface_frame_token token,p.pid pid from expected_frame_timeline_slice f join process p using(upid) where f.ts between {start-100000000} and {end+80000000} and (p.name like '%aeris.frame%' or p.pid={next(a['pid'] for a in m if a['name']=='start')})""")}
sf=defaultdict(list)
for f in frames:
 if f.proc.endswith('surfaceflinger') and f.display and f.dur>0:sf[f.display].append(f)
rows=[]
for f in frames:
 if not f.layer or not ('VRI-InputMethod#' in f.layer or 'frameprobe.Editor#' in f.layer):continue
 ms=[a for a in m if a['pid']==f.pid and a['token']==f.token]
 s=sf.get(f.display,[])
 g=s[0] if len(s)==1 else None
 row=dict(t=f.t,token=f.token,display=f.display,ime='InputMethod' in f.layer,app=f.t+f.dur if f.dur>0 else None,ok=f.ok,jank=f.jank,sev=f.severity,typ=f.present,pred=f.pred,tag=f.tag,pid=f.pid,exp=expected.get((f.pid,f.token)),sf=g.t+g.dur if g else None,sftyp=g.present if g else None,sfj=g.jank if g else None,events=[a['name'] for a in ms])
 rows.append(row)
counters={}
for pattern in ('VSP-period *','VSP-setPeriod *','HW_VSYNC_*','VSYNC-app','VSYNC-sf'):
 vals=q(f"""select c.ts,t.name,c.value from counter c join counter_track t on t.id=c.track_id where t.name glob '{pattern}' and c.ts between {start} and {end} order by c.ts""")
 if vals:
  counters[pattern]=[len(vals),min(a.value for a in vals),statistics.median(a.value for a in vals),max(a.value for a in vals),statistics.median([a.ts-b.ts for a,b in zip(vals[1:],vals)]) if len(vals)>1 else 0]
lost={a.name:a.value for a in q("select name,value from stats where (name like '%overrun%' or name like '%loss%' or name like '%discard%' or name like '%skipped%') and value>0")}
print(tag,'PID',set(f['pid'] for f in rows),'markers',len(m),'frames',len(rows),'rate',counters.get('VSP-period *'),'lost',lost)
print(Counter((f['ime'],f['typ'],f['jank']) for f in rows if 0<=f['t']<=end-start))
(lab/(tag+'.json')).write_text(json.dumps(dict(m=m,frames=rows,c=counters,lost=lost)))
tp.close()
