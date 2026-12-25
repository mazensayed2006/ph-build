/* the ported control-point solver, checked against the numbers Signal's Java produces by hand */
function bezControls(k){
  const n = k.length - 1;
  if(n < 2) return null;
  const a=new Array(n),b=new Array(n),c=new Array(n),r=new Array(n),p1=new Array(n),p2=new Array(n);
  a[0]=0;b[0]=2;c[0]=1;r[0]=k[0]+2*k[1];
  for(let i=1;i<n-1;i++){a[i]=1;b[i]=4;c[i]=1;r[i]=4*k[i]+2*k[i+1];}
  a[n-1]=2;b[n-1]=7;c[n-1]=0;r[n-1]=8*k[n-1]+k[n];
  for(let i=1;i<n;i++){const m=a[i]/b[i-1];b[i]=b[i]-m*c[i-1];r[i]=r[i]-m*r[i-1];}
  p1[n-1]=r[n-1]/b[n-1];
  for(let i=n-2;i>=0;--i)p1[i]=(r[i]-c[i]*p1[i+1])/b[i];
  for(let i=0;i<n-1;i++)p2[i]=2*k[i+1]-p1[i+1];
  p2[n-1]=0.5*(k[n]+p1[n-1]);
  return {p1,p2};
}
const r = bezControls([0,1,2]);
const near = (a,b) => Math.abs(a-b) < 1e-6;
let ok = true;
ok = ok && near(r.p1[0], 1/3) && near(r.p1[1], 4/3) && near(r.p2[0], 2/3) && near(r.p2[1], 5/3);
console.log(ok ? 'PASS control points match the hand-solved values (1/3, 4/3, 2/3, 5/3)' : 'FAIL ' + JSON.stringify(r));
const big = bezControls([0,0.2,0.55,0.9,1]);
const finite = big.p1.concat(big.p2).every(Number.isFinite);
console.log(finite ? 'PASS five points give finite control points' : 'FAIL');
process.exit(ok && finite ? 0 : 1);
