"use strict";
(() => {
  const cards = [...document.querySelectorAll(".plate")];
  const buttons = [...document.querySelectorAll("[data-filter]")];
  const q = document.getElementById("q");
  const total = document.getElementById("total");
  let group = "all";
  function show() {
    const query = q.value.trim().toLowerCase();
    const number = /^(?:图\s*|p)?0*(\d{1,2})$/i.exec(query);
    let count = 0;
    for (const card of cards) {
      const inGroup = group === "all" || group === card.dataset.cat ||
        (group === "hard" && Number(card.dataset.score) <= 3);
      const matches = !query || (number ? Number(card.id.slice(1)) === Number(number[1])
        : card.dataset.key.toLowerCase().includes(query));
      card.hidden = !inGroup || !matches;
      if (!card.hidden) count++;
    }
    buttons.forEach(b => b.setAttribute("aria-pressed", String(b.dataset.filter === group)));
    total.textContent = count + " / 61 张";
    document.getElementById("none").hidden = count !== 0;
  }
  buttons.forEach(b => b.addEventListener("click",() => {group=b.dataset.filter;show();}));
  q.addEventListener("input",show);
  function revealHash(hash,scroll) {
    if(!/^#p\d\d$/.test(hash)) return;
    const target=document.querySelector(hash);
    if(!target) return;
    if(target.hidden){group="all";q.value="";show();}
    if(scroll) target.scrollIntoView();
  }
  // A direct evidence link always works even after filtering out that image.
  document.addEventListener("click",e=>{
    const a=e.target.closest('a[href^="#p"]');
    if(a) revealHash(a.getAttribute("href"),false);
  });
  window.addEventListener("hashchange",()=>revealHash(location.hash,true));
  revealHash(location.hash,true);
  const views=[...document.querySelectorAll("[data-view]")];
  const img=document.getElementById("scene"), cap=document.getElementById("scene-cap");
  views.forEach(b=>b.addEventListener("click",()=>{
    const v=b.dataset.view;
    views.forEach(x=>x.setAttribute("aria-pressed",String(x===b)));
    img.src="evidence/snowfield-"+v+".webp";
    if(v==="observed"){img.alt="持镜：HUD 报告漏口 2，世界内无定位标记";cap.textContent="图 57：切回原景，可见只有左上角改变。";}
    else{img.alt="同机位无观察原景：没有 HUD";cap.textContent="图 27：原景，同机位、同光照。";}
  }));
})();
