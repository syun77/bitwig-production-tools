// Same ordered rules and normalized acoustic axes as PresetLanguage.java.
function createLanguage(dictionary) {
  const extra=['movement','noise','tonality','punch','sustain','definition','coherence','warmth'];
  const filler=new RegExp(dictionary.filler,'gu');
  const pluginRules=Object.entries(dictionary.plugins).map(([name,pattern])=>
    [name,new RegExp('(^|[^a-z0-9])(?:'+pattern+')(?![a-z0-9])','gu')]);
  const rules=dictionary.rules.map(([pattern,label,category,weights])=>({
    phrase:new RegExp('(^|[^a-z0-9])(?:'+pattern+')(?![a-z0-9])','gu'),
    label,category:category && new RegExp('^(?:'+category+')$','u'),weights
  }));
  const normalize=value=>value.normalize('NFKC').trim().toLowerCase();
  return function interpret(query,mode='auto') {
    const original=normalize(query);
    const japanese=/[ぁ-ヿ一-龯]/u.test(original);
    let rest=original.replace(/([ぁ-ヿ一-龯])(?=[a-z0-9])|([a-z0-9])(?=[ぁ-ヿ一-龯])/gu,'$1$2 ');
    const labels=[],categories=[],weights=Array(5+extra.length).fill(0);
    if (mode!=='keyword') for (const rule of rules) {
      const next=rest.replace(rule.phrase,'$1 ');
      if (next===rest) continue;
      rest=next;
      labels.push(rule.label);
      if (rule.category) categories.push(rule.category);
      rule.weights.forEach((w,i)=>weights[i]+=w);
    }
    const plugins=[];
    if (labels.length) for (const [name,pattern] of pluginRules) {
      const next=rest.replace(pattern,'$1 ');
      if (next!==rest) plugins.push(name);
      rest=next;
    }
    const remaining=rest.replace(filler,' ').trim();
    if (mode==='auto' && ((!japanese && (rest.trim() || labels.length<2 || labels.length===categories.length)) ||
        (!categories.length && remaining))) {
      plugins.length=labels.length=categories.length=0;
      weights.fill(0);
    }
    const terms=[...new Set((labels.length?remaining:original).split(/\s+/).filter(Boolean))];
    const total=weights.reduce((n,w)=>n+Math.abs(w),0);
    const clamp=x=>Math.min(1,Math.max(0,x));
    function score(row) {
      if (plugins.length && !plugins.includes(row.plugin)) return -1;
      if (categories.length && !normalize(row.category).split(/[,:+&]/).some(c=>categories.some(p=>p.test(c.trim())))) return -1;
      if (!terms.every(t=>row.search.includes(t))) return -1;
      if (!total) return 0;
      const m=row.measurements,b=m?.bandEnergyRatios;
      if (b?.length!==4) return -1;
      const axes=[row.tone?row.tone.brightness/100:clamp(.2*b[1]+.7*b[2]+b[3]),clamp(b[0]),clamp((m.sideMidDb+30)/33),
        m.attackSeconds/(m.attackSeconds+.05),m.releaseReachesEnd?1:m.releaseSeconds/(m.releaseSeconds+.45)];
      for (const key of extra) {
        if (weights[axes.length] && row.tone?.[key]==null) return -1;
        axes.push((row.tone?.[key]??0)/100);
      }
      const sum=weights.reduce((n,w,i)=>n+Math.abs(w)*(w<0?1-axes[i]:axes[i]),0);
      return Math.round(10000*sum/total);
    }
    return {labels,plugins,terms,measured:total>0,score};
  };
}
if (typeof module!=='undefined') module.exports={createLanguage};
