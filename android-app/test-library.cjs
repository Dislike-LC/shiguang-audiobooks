const fs=require('fs'),vm=require('vm'),assert=require('assert');
for(const path of ['app/assets/app.js','../shiguang/dist/app.js']){
 const s=fs.readFileSync(path,'utf8');
 assert(!s.includes('const samples='));
 for(const records of [[],[{id:'demo-0',demo:true},{id:'user-1',title:'我的书'},{id:'user-2',title:'我的书',demo:false}]]){
  const deleted=[],get={},tx={objectStore:()=>({getAll:()=>get,delete:id=>deleted.push(id)})},req={result:{transaction:()=>tx}};
  let rendered=0;const c={indexedDB:{open:()=>req},render:()=>rendered++,toast:()=>{},requestNativeState:()=>{},books:[],BookModel:require('./app/assets/book-model.js')};vm.createContext(c);
  vm.runInContext(s.slice(s.indexOf('const req=indexedDB.open'),s.indexOf("window.addEventListener('beforeunload'")),c);
  req.onsuccess();get.result=records;get.onsuccess();tx.oncomplete();
  assert.deepEqual(deleted,records.filter(b=>b.demo===true).map(b=>b.id));
  assert.deepEqual(Array.from(c.books,b=>b.id),records.filter(b=>b.demo!==true).map(b=>b.id));assert.equal(rendered,1);
 }
}
console.log('PASS: fresh library stays empty; old bundled samples removed; user imports retained in Android and web');
