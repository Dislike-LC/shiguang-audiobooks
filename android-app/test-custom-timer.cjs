const {chromium}=require('./tools/browser/node_modules/playwright-core');
const assert=require('assert'),fs=require('fs');
(async()=>{const browser=await chromium.launch({executablePath:'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});try{
 const page=await browser.newPage({viewport:{width:390,height:844},isMobile:true,hasTouch:true}),errors=[];
 page.on('pageerror',e=>errors.push(e.message));await page.addInitScript(()=>{
  window.__timers=[];window.NativeSpeech={setSleepTimer(ms){window.__timers.push(ms)},stop(){},playBook(json){window.__config=JSON.parse(json)},requestPlaybackState(){}};
 });
 await page.clock.install();await page.goto('http://127.0.0.1:8765');await page.locator('.empty').waitFor();
 await page.locator('#file').setInputFiles({name:'原创定时测试.txt',mimeType:'text/plain',buffer:Buffer.from('第一章\n一段原创测试文字。\n第二章\n继续阅读。')});await page.locator('.book-card').click();
 const open=async()=>{if(!await page.locator('#timer-sheet').isVisible())await page.locator('#timer').click()};
 const submit=async value=>{await page.locator('#custom-timer-minutes').fill(value);await page.locator('#custom-timer-form button').click()};
 await open();await page.locator('[data-minutes="15"]').click();const original=await page.evaluate(()=>sleepDeadline);
 for(const bad of ['','0','-1','1.5','1441']){await open();await submit(bad);assert(await page.locator('#custom-timer-error').isVisible());assert.equal(await page.evaluate(()=>sleepDeadline),original,'invalid input must retain previous timer');}
 for(const minutes of [1,181,1440]){await submit(String(minutes));assert.equal(await page.evaluate(()=>window.__timers.at(-1)),minutes*60000);assert(!await page.locator('#timer-sheet').isVisible());await open();}
 await submit('7');await page.locator('#play').click();assert.equal(await page.locator('#timer-label').textContent(),'7:00');
 await page.clock.fastForward(7*60000+100);assert(!await page.locator('#reader').isVisible());assert.equal(await page.evaluate(()=>window.__timers.at(-1)),0);assert.equal(await page.locator('#mini-play').getAttribute('aria-label'),'播放');
 await page.locator('.book-card').click();await open();await submit('9');await page.locator('#play').click();
 await page.evaluate(()=>window.onNativePlaybackState({bookId:active.id,requestId:nativeRequestId,pos:active.pos,offset:0,playing:true,sleepAt:0,sleepExpired:false}));assert.equal(await page.locator('#timer-label').textContent(),'','native cancellation clears UI timer');
 await open();await submit('11');await page.evaluate(()=>window.onNativePlaybackState({bookId:active.id,requestId:nativeRequestId,pos:active.pos,offset:0,playing:false,sleepAt:0,sleepExpired:true}));assert(!await page.locator('#reader').isVisible(),'native expiry closes player before zero-deadline sync');
 await page.locator('.book-card').click();await open();await submit('90');await open();await page.locator('[data-minutes="30"]').click();await page.clock.fastForward(29*60000);assert(await page.locator('#reader').isVisible());await page.clock.fastForward(60000+100);assert(!await page.locator('#reader').isVisible());
 await page.locator('.book-card').click();await open();await submit('20');await open();await page.locator('#cancel-timer').click();await page.clock.fastForward(21*60000);assert(await page.locator('#reader').isVisible());
 fs.mkdirSync('output/screenshots-timer',{recursive:true});await open();await page.locator('#custom-timer-minutes').fill('75');await page.screenshot({path:'output/screenshots-timer/custom-phone.png'});
 await page.setViewportSize({width:320,height:640});const form=await page.locator('#custom-timer-form').boundingBox();assert(form.x>=0&&form.x+form.width<=320);
 await page.setViewportSize({width:844,height:390});await page.locator('#custom-timer-minutes').scrollIntoViewIfNeeded();const field=await page.locator('#custom-timer-minutes').boundingBox();assert(field.y>=0&&field.y+field.height<=390);await page.screenshot({path:'output/screenshots-timer/custom-landscape.png'});
 assert.deepEqual(errors,[]);console.log('PASS: invalid custom durations preserve timer; 1/181/1440 minute bounds; 7 minute expiry; native cancel/expiry sync; preset replacement/cancel; phone/narrow/landscape layout');
}finally{await browser.close()}})().catch(e=>{console.error(e);process.exitCode=1});
