const {chromium}=require('./tools/browser/node_modules/playwright-core');
const assert=require('assert');
(async()=>{const browser=await chromium.launch({executablePath:'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});try{
 const page=await browser.newPage({viewport:{width:390,height:844}}),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.addInitScript(()=>{
  window.__config=null;window.__state=null;
  window.NativeSpeech={playBook(json){const c=JSON.parse(json);window.__config=c;window.__state={bookId:c.bookId,title:c.title,pos:c.pos,offset:c.offset,playing:true,requestId:c.requestId};queueMicrotask(()=>window.onNativePlaybackState(window.__state));},stop(){if(window.__state){const state={...window.__state,playing:false};window.__state=state;queueMicrotask(()=>window.onNativePlaybackState(state));}},requestVoiceCatalog(){window.onNativeVoiceCatalog?.({ready:true,voices:[{id:'male',name:'中文男声',gender:'male',quality:300,network:false}]})},requestPlaybackState(){if(window.__state)queueMicrotask(()=>window.onNativePlaybackState(window.__state));},seekBookOffset(id,pos,offset){if(window.__state){window.__state={...window.__state,pos,offset};queueMicrotask(()=>window.onNativePlaybackState(window.__state));}}};
 });
 await page.goto('http://127.0.0.1:8765');await page.locator('.empty').waitFor();
 await page.locator('#file').setInputFiles({name:'媒体播放测试.txt',mimeType:'text/plain',buffer:Buffer.from('第一章\n第二章\n第三章')});await page.locator('.book-card').click();await page.locator('#play').click();
 await page.waitForFunction(()=>window.__config?.paras.length===3);assert.equal(await page.evaluate(()=>window.__config.gender),'female');
 await page.locator('#tone').click();await page.locator('[data-gender="male"]').click();assert.equal(await page.evaluate(()=>window.__config.gender),'male');
 await page.evaluate(()=>{window.__state={...window.__state,pos:1,offset:1,playing:true};window.onNativePlaybackState(window.__state)});
 assert.equal(await page.locator('#position-label').textContent(),'本章 · 2 / 3 章');assert(await page.locator('#text .current .spoken').count());
 await page.evaluate(()=>{window.__state={...window.__state,playing:false};window.onNativePlaybackState(window.__state)});assert.equal(await page.locator('#play').getAttribute('aria-label'),'播放');
 await page.locator('#play').click();assert.equal(await page.evaluate(()=>window.__config.offset),1);
 await page.evaluate(()=>window.onNativePlaybackState({...window.__state,pos:0,requestId:'stale-request'}));assert.equal(await page.locator('#position-label').textContent(),'本章 · 2 / 3 章');
 await page.locator('#play').click();await page.locator('#next').click();assert.equal(await page.evaluate(()=>window.__state.pos),2);
 await page.evaluate(()=>window.onNativePlaybackState({...window.__state,finished:true,offset:4}));await page.locator('#play').click();assert.equal(await page.evaluate(()=>window.__config.pos),0);
 assert.deepEqual(errors,[]);console.log('PASS: native queue handoff, gender forwarding, lockscreen state/progress synchronization, pause/resume offset, stale event rejection, paused seek, replay');
}finally{await browser.close()}})().catch(e=>{console.error(e);process.exitCode=1});
