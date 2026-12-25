// Keep the metric and recipe normalization in sync with PresetSimilarity.java.
function recipe(row) {
  return row.revision.replace(/^(cat140-[a-z]+-g[0-9]+-[a-f0-9]{8}-v1)(?:-xp1000)?(?:-tail30)?$/, '$1');
}

function usable({measurements: m}) {
  const bands = m?.bandEnergyRatios;
  return !m?.releaseReachesEnd && Number.isFinite(m?.sideMidDb)
    && [m.attackSeconds, m.releaseSeconds].every(x => Number.isFinite(x) && x >= 0)
    && bands?.length === 4 && bands.every(x => Number.isFinite(x) && x >= 0 && x <= 1)
    && Math.abs(bands.reduce((a,b) => a+b, 0) - 1) < .001;
}

function distance(a, b) {
  const time = (x,y,floor) => Math.min(1, Math.abs(Math.log((x+floor)/(y+floor))) / Math.log(16));
  const side = m => Math.max(-36, Math.min(6, m.sideMidDb));
  const sum = a.bandEnergyRatios.reduce((s,x,i) => s + (Math.sqrt(x)-Math.sqrt(b.bandEnergyRatios[i]))**2, 0);
  const spectrum = Math.min(1, Math.sqrt(sum/2));
  const attack = time(a.attackSeconds, b.attackSeconds, .01);
  const release = time(a.releaseSeconds, b.releaseSeconds, .05);
  const stereo = Math.abs(side(a)-side(b))/42;
  const score = 1 - (.5*spectrum + .2*attack + .15*release + .15*stereo);
  return {score, spectrum, attack, release, stereo};
}

function rank(rows, ref, other=true, strict=true) {
  if (!usable(ref)) return [];
  const hits = [];
  for (const row of rows) {
    if (row.id === ref.id || (other && row.plugin === ref.plugin) || !usable(row)) continue;
    const same = recipe(row) === recipe(ref) && row.noteOffSeconds === ref.noteOffSeconds;
    if (strict && !same) continue;
    hits.push({row, same, ...distance(ref.measurements, row.measurements)});
  }
  return hits.sort((a,b) => b.score-a.score || a.row.id.localeCompare(b.row.id, 'en'));
}

if (typeof module !== 'undefined') module.exports = {rank};
