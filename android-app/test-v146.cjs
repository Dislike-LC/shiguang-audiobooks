const {chromium}=require('./tools/browser/node_modules/playwright-core');
const assert=require('assert'),fs=require('fs');
(async()=>{
 const browser=await chromium.launch({executablePath:'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});
 try{
  const page=await browser.newPage({viewport:{width:390,height:844},deviceScaleFactor:3,isMobile:true,hasTouch:true});
  const errors=[];page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{
   const catalog={ready:true,voices:[{id:'zh-male-high',name:'中文男声 高品质',gender:'male',network:false,quality:400},{id:'zh-female',name:'中文女声',gender:'female',network:false,quality:300},{id:'opaque-local',name:'cmn-unknown-local',gender:'unknown',network:false,quality:500}]};
   const emit=()=>queueMicrotask(()=>window.onNativePlaybackState?.(window.__state));
   window.NativeSpeech={
    playBook(json){window.__config=JSON.parse(json);const c=window.__config;window.__state={bookId:c.bookId,title:c.title,pos:c.pos,offset:c.offset,playing:true,requestId:c.requestId};emit()},
    stop(){if(window.__state){window.__state={...window.__state,playing:false};emit()}},
    seekBookOffset(id,pos,offset){if(window.__state){window.__state={...window.__state,pos,offset,finished:false};emit()}},
    requestPlaybackState(){if(window.__state)emit()},requestVoiceCatalog(){window.onNativeVoiceCatalog?.(catalog)},
    previewVoice(id){window.__preview=id},stopVoicePreview(){window.__preview=null},setReadingImmersive(){},batteryLevel(){return 80}
   };
  });
  await page.goto('http://127.0.0.1:8765');await page.locator('.empty').waitFor();
  const text='演示书名\n第一章 夜雨\n'+('窗外的雨轻轻落下，街上的行人放慢了脚步。'.repeat(22))+'\n短句。\n第二章 清晨\n'+('天亮之后，他沿着小路走向车站。'.repeat(45))+'\n第三章 归途\n故事结束。';
  await page.locator('#file').setInputFiles({name:'章节与排版测试.txt',mimeType:'text/plain',buffer:Buffer.from(text)});await page.locator('.book-card').click();
  await page.locator('#chapter-open').click();assert.equal(await page.locator('[data-listen-chapter]').count(),4);
  await page.locator('[data-listen-chapter]').nth(1).click();assert((await page.locator('#chapter-title').textContent()).startsWith('第一章'));
  await page.locator('#play').click();await page.waitForFunction(()=>window.__config?.chapters.length===4);
  await page.locator('#progress').evaluate(el=>{el.value=500;el.dispatchEvent(new Event('input'));el.dispatchEvent(new Event('change'))});
  await page.waitForFunction(()=>window.__config.offset>0);assert((await page.locator('#chapter-title').textContent()).startsWith('第一章'));
  assert(Math.abs(Number(await page.locator('#progress').inputValue())-500)<4);
  const pos=await page.evaluate(()=>window.__config.pos);assert(pos>=2,'seek remains inside the first chapter body');
  const seek=await page.locator('#progress').boundingBox();await page.mouse.move(seek.x+30,seek.y+seek.height/2);await page.mouse.down();await page.mouse.move(seek.x+seek.width*.9,seek.y+seek.height/2);await page.mouse.up();
  assert((await page.locator('#chapter-title').textContent()).startsWith('第一章'));assert(Number(await page.locator('#progress').inputValue())>850);
  await page.locator('#next').click();await page.waitForFunction(()=>window.__config.pos>2&&window.__config.offset===0);assert((await page.locator('#chapter-title').textContent()).startsWith('第二章'));assert.equal(await page.locator('#progress').inputValue(),'0');
  await page.locator('#prev').click();assert((await page.locator('#chapter-title').textContent()).startsWith('第一章'));
  await page.locator('#tone').click();await page.locator('[data-gender=male]').click();assert.equal(await page.evaluate(()=>window.__config.gender),'male');assert.equal(await page.evaluate(()=>window.__config.pitch),1.08);assert.equal(await page.evaluate(()=>window.__config.rate),.92);
  await page.locator('[data-tone=history]').click();assert.equal(await page.evaluate(()=>window.__config.pitch),.88);assert.equal(await page.evaluate(()=>window.__config.rate),.88);
  await page.locator('#tone').click();await page.locator('[data-tone=logic]').click();assert.equal(await page.evaluate(()=>window.__config.pitch),1);assert.equal(await page.evaluate(()=>window.__config.rate),1.04);
  assert.equal(await page.locator('#voice-sheet,#offline-pack-card,#voice-choose').count(),0);
  await page.locator('#read-mode').click();await page.waitForFunction(()=>+document.querySelector('#reading-page').textContent.split('/')[1]>1);
  fs.mkdirSync('output/screenshots-v146',{recursive:true});
  for(const [name,width,height] of [['phone',390,844],['tablet-portrait',800,1280],['tablet-landscape',1280,800],['phone-landscape',844,390],['narrow',320,640]]){
   await page.setViewportSize({width,height});await page.waitForTimeout(350);
   await page.locator('#reading-menu').click();
   await page.locator('#reading-larger').evaluate(el=>{for(let i=0;i<30;i++)el.click()});
   assert.equal(await page.locator('#reading-font-size').textContent(),'64');assert(await page.locator('#reading-larger').isDisabled());
   await page.locator('#reading-menu').click();await page.waitForTimeout(250);
   const layout=await page.evaluate(()=>{const v=document.querySelector('#page-viewport'),f=document.querySelector('#page-flow'),r=v.getBoundingClientRect();return {x:r.x,y:r.y,w:r.width,h:r.height,size:parseFloat(getComputedStyle(f).fontSize),text:f.textContent,page:document.querySelector('#reading-page').textContent,device:document.querySelector('#reader').dataset.readingLayout}});
   assert.equal(layout.size,64);assert(layout.x>=0&&layout.x+layout.w<=width+.5);assert(layout.y>=0&&layout.y+layout.h<=height);assert(layout.w>=200&&layout.h>200);
   assert.equal(layout.device,Math.min(width,height)>=600?'tablet':'phone');assert(!layout.text.includes('\ufffd'));
   const before=await page.locator('#reading-page').textContent();await page.locator('#page-viewport').press('ArrowRight');assert.notEqual(await page.locator('#reading-page').textContent(),before);
   await page.screenshot({path:`output/screenshots-v146/reading-${name}.png`});
  }
  // Enlarging and resizing keep a character anchor, including inside long paragraphs.
  await page.setViewportSize({width:800,height:1280});await page.waitForTimeout(350);
  await page.locator('#reading-menu').click();await page.locator('#reading-toc-open').click();await page.locator('[data-chapter-pos]').nth(2).click();
  await page.locator('#page-viewport').press('ArrowRight');const bookmark=await page.evaluate(()=>({...active.readingAnchor}));assert(bookmark.offset>0);
  await page.setViewportSize({width:1280,height:800});await page.waitForTimeout(350);const after=await page.evaluate(()=>({...active.readingAnchor}));assert.deepEqual(after,bookmark,'rotation preserves exact character anchor');
  await page.reload();await page.locator('.book-card').click();await page.locator('#read-mode').click();assert.equal(await page.locator('#reading-font-size').textContent(),'64');
  await page.locator('#reading-menu').click();await page.locator('#reading-to-listen').click();await page.locator('#chapter-open').click();await page.screenshot({path:'output/screenshots-v146/chapters.png'});await page.locator('#close-chapter-sheet').click();
  assert.deepEqual(errors,[]);console.log('PASS: chapter picker/skip, chapter-local drag and char offsets, exact 1.4.5 voice presets, 14–64 font, phone/tablet portrait/landscape/narrow layouts and reading anchors');
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
