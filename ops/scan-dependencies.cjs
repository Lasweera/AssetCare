// Fails when a runtime dependency has a known vulnerability in osv.dev. Input: mvn dependency:list output.
const fs=require('fs');
const deps=fs.readFileSync(process.argv[2],'utf8').split('\n').map(l=>l.trim().split(/\s/)[0].split(':')).filter(p=>p.length>=5)
  .map(p=>({name:p[0]+':'+p[1],version:p[p.length-2]}));
(async()=>{
 const r=await (await fetch('https://api.osv.dev/v1/querybatch',{method:'POST',body:JSON.stringify({queries:deps.map(d=>({package:{ecosystem:'Maven',name:d.name},version:d.version}))})})).json();
 if(!deps.length)throw new Error('No dependencies read');
 console.log(deps.length,'dependencies checked');
 if(r.results.some(x=>x.vulns))process.exitCode=1;
 for(const [i,x] of r.results.entries()) for(const v of x.vulns||[]){
   const d=await (await fetch('https://api.osv.dev/v1/vulns/'+v.id)).json();
   console.log(deps[i].name,deps[i].version,v.id,d.database_specific?.severity,(d.summary||'').slice(0,110),'fixed:',(d.affected||[]).flatMap(a=>a.ranges||[]).flatMap(g=>g.events).map(e=>e.fixed).filter(Boolean).join(','));
 }
})();
