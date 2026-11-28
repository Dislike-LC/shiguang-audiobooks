(function(){
  let prefs={theme:'normal',size:Math.max(20,Math.min(30,Math.round(Math.min(innerWidth,innerHeight)*.04))),font:'sans'},page=0,total=1,step=1,layout='',ready=false,battery=null,resizeTimer,touch=null;
  try{Object.assign(prefs,JSON.parse(localStorage.getItem('shiguang-reading')||'{}'))}catch(e){}
  prefs.size=Math.max(14,Math.min(64,Number(prefs.size)||20));
  const viewport=$('#page-viewport'),flow=$('#page-flow'),card=$('#reading-settings');
  function persistPrefs(){try{localStorage.setItem('shiguang-reading',JSON.stringify(prefs))}catch(e){}}
  function nativeImmersive(value){if(window.NativeSpeech&&typeof NativeSpeech.setReadingImmersive==='function')NativeSpeech.setReadingImmersive(value)}
  function applyPrefs(){const reader=$('#reader');reader.dataset.readingTheme=['normal','eye','ink'].includes(prefs.theme)?prefs.theme:'normal';reader.dataset.readingFont=prefs.font;reader.style.setProperty('--reading-size',prefs.size+'px');$('#reading-font-size').textContent=prefs.size;$('#reading-font-label').textContent=({sans:'系统黑体',serif:'宋体衬线',kai:'楷体风格'})[prefs.font]||'系统黑体';document.querySelectorAll('[data-font]').forEach(b=>{b.classList.toggle('selected',b.dataset.font===prefs.font);b.setAttribute('aria-pressed',String(b.dataset.font===prefs.font))});document.querySelectorAll('[data-reading-theme]').forEach(b=>b.classList.toggle('active',b.dataset.readingTheme===prefs.theme));$('#reading-smaller').disabled=prefs.size<=14;$('#reading-larger').disabled=prefs.size>=64}
  function adaptLayout(){
    const reader=$('#reader'),w=reader.clientWidth,h=reader.clientHeight,ratio=w/Math.max(1,h),short=Math.min(w,h);
    const side=Math.round(Math.max(20,Math.min(64,short*.05))),top=h<500?42:58,bottom=h<500?44:65;
    reader.style.setProperty('--reading-side',side+'px');reader.style.setProperty('--reading-top',top+'px');reader.style.setProperty('--reading-bottom',bottom+'px');
    reader.style.setProperty('--reading-measure',Math.round(prefs.size*(short>=600?29:27))+'px');
    reader.style.setProperty('--reading-leading',h<500?'1.5':ratio>.9?'1.65':'1.8');
    reader.dataset.readingLayout=short>=600?'tablet':'phone';
    reader.dataset.readingResolution=Math.round(w*devicePixelRatio)+'x'+Math.round(h*devicePixelRatio);
  }
  function currentLayout(){return [viewport.clientWidth,viewport.clientHeight,prefs.size,prefs.font,'v2'].join(':')}
  function characterPage(p,offset=0){
    if(!p||!p.firstChild)return 0;const text=p.firstChild,range=document.createRange();const n=Math.min(text.length-1,Math.max(0,offset));
    if(n<0)return 0;range.setStart(text,n);range.setEnd(text,n+1);const r=range.getBoundingClientRect(),base=flow.getBoundingClientRect();return Math.max(0,Math.floor((r.left-base.left+.5)/step));
  }
  function paragraphPage(pos,offset=0){return characterPage(flow.querySelector(`[data-reading-pos="${pos}"]`),offset)}
  function paginate(restore=true){
    if(!readMode||!active)return;ready=false;adaptLayout();flow.style.transform='none';const width=viewport.clientWidth;if(!width)return;
    flow.style.columnWidth=width+'px';step=width+48;total=Math.max(1,Math.round((flow.scrollWidth+48)/step));layout=currentLayout();
    const stored=active.readingPage;page=restore&&stored&&stored.layout===layout&&stored.pos===active.pos&&stored.offset===(active.nativeOffset||0)?stored.page:paragraphPage(active.pos,active.nativeOffset||0);
    ready=true;showPage(page,false);active.readingPage={layout,page,pos:active.pos,offset:active.nativeOffset||0};save(active);
  }
  function showPage(next,remember=true){page=Math.max(0,Math.min(total-1,next));flow.style.transform=`translateX(${-page*step}px)`;$('#reading-page').textContent=(page+1)+' / '+total;if(remember)rememberPage()}
  function rememberPage(){
    if(!ready||!active)return;const rect=viewport.getBoundingClientRect();let first=null;
    for(const p of flow.children){if([...p.getClientRects()].some(r=>r.right>rect.left+1&&r.left<rect.right-1)){first=p;break}}
    if(first){
      let lo=0,hi=first.firstChild?.length||0;while(lo<hi){const mid=(lo+hi)>>1;if(characterPage(first,mid)<page)lo=mid+1;else hi=mid;}
      active.pos=+first.dataset.readingPos;active.nativeOffset=lo;active.readingAnchor={pos:active.pos,offset:lo};
    }
    active.readingPage={layout,page,pos:active.pos,offset:active.nativeOffset||0};active.last=Date.now();save(active);
  }
  function toggleMenu(open){if(!open&&$('#font-sheet').open)$('#font-sheet').close();card.hidden=!open;$('#reading-menu').setAttribute('aria-expanded',String(open));if(open){$('#reading-settings-main').hidden=false;$('#reading-toc').hidden=true;applyPrefs()}}
  function chapters(){return BookModel.model(active).chapters}
  function openToc(){const items=chapters();$('#reading-chapters').innerHTML=items.map(c=>`<button data-chapter-pos="${c.pos}">${esc(c.title)}</button>`).join('');$('#reading-settings-main').hidden=true;$('#reading-toc').hidden=false}
  function updateStatus(){if(!readMode)return;$('#reading-clock').textContent=new Date().toLocaleTimeString('zh-CN',{hour:'2-digit',minute:'2-digit',hour12:false});let level=null;if(window.NativeSpeech&&typeof NativeSpeech.batteryLevel==='function'){const n=Number(NativeSpeech.batteryLevel());if(n>=0&&n<=100)level=n}else if(battery)level=Math.round(battery.level*100);$('#reading-battery').textContent=level===null?'':level+'%';$('#reading-battery').hidden=level===null;}
  if(navigator.getBattery)navigator.getBattery().then(b=>{battery=b;b.addEventListener('levelchange',updateStatus);updateStatus()}).catch(()=>{});
  window.readingView={enter(){ready=false;if(BookModel.normalize(active))save(active);applyPrefs();const headings=new Set(BookModel.model(active).chapters.filter(c=>c.title!=='正文'&&c.title!=='开篇').map(c=>c.pos));flow.innerHTML=active.paras.map((t,i)=>`<p data-reading-pos="${i}" class="${headings.has(i)?'chapter-heading':''}">${esc(t)}</p>`).join('');nativeImmersive(true);toggleMenu(false);updateStatus();requestAnimationFrame(()=>paginate());},leave(){rememberPage();ready=false;toggleMenu(false);nativeImmersive(false);},remember:rememberPage};
  window.onReadingBack=function(){if($('#font-sheet').open){$('#font-sheet').close();return true;}if(!readMode)return false;if(!card.hidden)toggleMenu(false);else setMode(false);return true};
  $('#reading-menu').onclick=()=>toggleMenu(card.hidden);
  document.querySelectorAll('[data-reading-theme]').forEach(b=>b.onclick=()=>{prefs.theme=b.dataset.readingTheme;applyPrefs();persistPrefs()});
  function changeFont(delta){rememberPage();prefs.size=Math.max(14,Math.min(64,prefs.size+delta));applyPrefs();persistPrefs();paginate(false)}
  $('#reading-smaller').onclick=()=>changeFont(-2);$('#reading-larger').onclick=()=>changeFont(2);$('#reading-font').onclick=()=>{applyPrefs();$('#font-sheet').dataset.theme=prefs.theme;$('#font-sheet').showModal()};document.querySelectorAll('[data-font]').forEach(b=>b.onclick=()=>{rememberPage();prefs.font=b.dataset.font;applyPrefs();persistPrefs();paginate(false);$('#font-sheet').close()});$('#close-font-sheet').onclick=()=>$('#font-sheet').close();$('#font-sheet').onclick=e=>{if(e.target!==$('#font-sheet'))return;const r=e.target.getBoundingClientRect();if(e.clientX<r.left||e.clientX>r.right||e.clientY<r.top||e.clientY>r.bottom)e.target.close()};
  $('#reading-toc-open').onclick=openToc;$('#reading-toc-back').onclick=()=>{$('#reading-settings-main').hidden=false;$('#reading-toc').hidden=true};$('#reading-chapters').onclick=e=>{const b=e.target.closest('[data-chapter-pos]');if(b){active.pos=+b.dataset.chapterPos;active.nativeOffset=0;delete active.readingAnchor;showPage(paragraphPage(active.pos));toggleMenu(false)}};
  $('#reading-to-listen').onclick=()=>setMode(false);$('#reading-to-library').onclick=closeReader;
  viewport.onclick=e=>{if(!card.hidden){toggleMenu(false);return}const r=viewport.getBoundingClientRect();showPage(page+(e.clientX<r.left+r.width*.35?-1:1))};
  viewport.addEventListener('touchstart',e=>{touch={x:e.changedTouches[0].clientX,y:e.changedTouches[0].clientY}},{passive:true});
  viewport.addEventListener('touchend',e=>{if(!touch)return;const dx=e.changedTouches[0].clientX-touch.x,dy=e.changedTouches[0].clientY-touch.y;touch=null;if(Math.abs(dx)>40&&Math.abs(dx)>Math.abs(dy)){e.preventDefault();if(!card.hidden)toggleMenu(false);else showPage(page+(dx<0?1:-1))}},{passive:false});
  viewport.onkeydown=e=>{if(['ArrowRight','ArrowLeft',' '].includes(e.key)){e.preventDefault();showPage(page+(e.key==='ArrowLeft'?-1:1))}};
  window.addEventListener('resize',()=>{if(readMode){clearTimeout(resizeTimer);resizeTimer=setTimeout(()=>{paginate(false)},150)}});
  if(window.ResizeObserver)new ResizeObserver(()=>{if(readMode&&ready&&layout!==currentLayout()){clearTimeout(resizeTimer);resizeTimer=setTimeout(()=>paginate(false),100)}}).observe(viewport);
  setInterval(updateStatus,15000);
})();
