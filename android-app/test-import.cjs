const fs=require('fs'),vm=require('vm'),assert=require('assert');
const source=fs.readFileSync('app/assets/app.js','utf8');
function extract(start,end){return source.slice(source.indexOf(start),end?source.indexOf(end,source.indexOf(start)):undefined);}
let saved=[],messages=[],renders=0,failStorage=false;
const context={TextDecoder,Uint8Array,Date,Math,Array,Promise,Error,console,books:[],window:{crypto:{}},crypto:{},toast:m=>messages.push(m),render:()=>renders++,$:()=>({value:''}),db:{transaction(){const t={objectStore(){return {put(b){setImmediate(()=>{if(failStorage)t.onabort();else{saved.push(b);t.oncomplete();}});}}}};return t;}}};
vm.createContext(context);
vm.runInContext(extract('function splitText','async function parseEpub')+extract('async function importFiles','function bookId')+extract('function bookId',"$('#import').onclick"),context);
async function run(){
  const cases=[['UTF8.txt',Buffer.from('中文第一段。\n中文第二段！')],['GBK.TXT',Buffer.from('d6d0cec4','hex')],['UTF16.txt',Buffer.concat([Buffer.from([255,254]),Buffer.from('中文书籍','utf16le')])]];
  for(const [name,bytes] of cases){await context.importFiles([{name,size:bytes.length,arrayBuffer:async()=>bytes.buffer.slice(bytes.byteOffset,bytes.byteOffset+bytes.byteLength)}]);}
  assert.equal(saved.length,3);assert.equal(context.books.length,3);assert.equal(saved[1].paras.join(''),'中文');assert.equal(saved[2].paras.join(''),'中文书籍');assert.equal(new Set(saved.map(b=>b.id)).size,3);
  failStorage=true;await context.importFiles([{name:'失败.txt',size:3,arrayBuffer:async()=>new Uint8Array([97,98,99]).buffer}]);assert.equal(context.books.length,3);assert(messages.at(-1).includes('保存失败'));
  let imported=[],clicks=0;const nodes={'#import':{},'#import2':{}};
  const bridge={window:{},Uint8Array,Promise,atob:s=>Buffer.from(s,'base64').toString('binary'),toast:()=>{},NativeSpeech:{chooseBooks:()=>clicks++},document:{querySelector:s=>nodes[s]},importFiles:async files=>{const f=files[0];imported.push([f.name,Buffer.from(await f.arrayBuffer())]);}};
  vm.createContext(bridge);vm.runInContext(fs.readFileSync('app/assets/native-import.js','utf8'),bridge);
  nodes['#import'].onclick();assert.equal(clicks,1);
  const native=bridge.window.NativeImport,bytes=Buffer.from('从安卓文件选择器导入。'.repeat(10000));
  native.begin('1','本地书籍.txt');for(let i=0;i<bytes.length;i+=49152)native.chunk('1',bytes.subarray(i,i+49152).toString('base64'));await native.end('1');
  assert.equal(imported[0][0],'本地书籍.txt');assert(imported[0][1].equals(bytes));
  native.begin('2','取消.txt');native.error('读取失败','2');await native.end('2');assert.equal(imported.length,1);
  console.log('PASS: UTF-8/GBK/UTF-16 TXT, legacy UUID fallback, commit-before-success, storage failure, native picker, chunk integrity, read failure cleanup');
}
run().catch(e=>{console.error(e);process.exitCode=1;});
