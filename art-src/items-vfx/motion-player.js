/* Deposited after the frozen native RGBA table by plates.py; no service or remote code. */
(() => {
  'use strict';
  const data = window.frostNativeFrames;
  const region = document.querySelector('[data-motion]');
  if (!data || !region) return;
  const sel=region.querySelector('select'), step=region.querySelector('input'), toggle=region.querySelector('button');
  const inks=[...region.querySelectorAll('canvas')].map(c=>c.getContext('2d'));
  const counter=region.querySelector('output');
  const reduced=matchMedia('(prefers-reduced-motion: reduce)');
  let i=0, timer=0, playing=false;
  for (const [key,v] of Object.entries(data)) sel.add(new Option(v.label,key));
  function paint(next) {
    const f=data[sel.value].frames;
    i=next % f.length; step.max=String(f.length-1); step.value=String(i);counter.value=(i+1)+' / '+f.length;
    const pixel=new ImageData(8,8);const raw=atob(f[i]);for(let j=0;j<raw.length;j++) pixel.data[j]=raw.charCodeAt(j);
    for(const ctx of inks)ctx.putImageData(pixel,0,0);
  }
  function play(on) {
    clearInterval(timer);playing=!!on;toggle.setAttribute('aria-pressed',String(playing));toggle.textContent=playing?'暂停':'播放';
    if(playing) timer=setInterval(()=>paint(i+1),145);
  }
  sel.addEventListener('change',()=>paint(0));
  step.addEventListener('input',()=>{play(false);paint(Number(step.value));});
  toggle.addEventListener('click',()=>play(!playing));
  reduced.addEventListener('change',e=>{if(e.matches)play(false);});
  document.addEventListener('visibilitychange',()=>{if(document.hidden)play(false);});
  region.hidden=false;sel.value='silver_trail';paint(0);play(!reduced.matches);
})();
