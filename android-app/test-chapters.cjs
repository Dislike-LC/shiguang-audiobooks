const assert=require('assert');
const m=require('./app/assets/book-model.js');
const b={paras:['书名','第一章 车站','一'.repeat(900),'短句。','第二章 天亮','尾声内容。'],pos:1};
assert.deepEqual(m.model(b).chapters.map(c=>c.pos),[0,1,4]);
assert.equal(m.progress(b).fraction,0);
const halfway=m.target(b,.5);
assert.equal(halfway.pos,2);assert(halfway.offset>400&&halfway.offset<500);
const restored={...b,pos:halfway.pos,nativeOffset:halfway.offset};
assert(Math.abs(m.progress(restored).fraction-.5)<.002);
assert(m.target(b,1).pos<4,'100% must remain in current chapter');
assert.equal(m.target(b,0).pos,1);
const epub={paras:['封面','一','二','三'],chapters:[{pos:3,title:'B'},{pos:1,title:'A'},{pos:1,title:'重复'},{pos:99,title:'坏数据'}],pos:3};
assert.deepEqual(m.model(epub).chapters.map(c=>c.pos),[0,1,3]);
assert.equal(m.progress(epub).index,2);
const unicode={paras:['第1章','😀😀😀😀'],pos:0};
for(let i=0;i<=1000;i++){const t=m.target(unicode,i/1000);assert(!/[\uDC00-\uDFFF]/.test(unicode.paras[t.pos][t.offset]||''));}
const old={paras:['第一章','“你好吗？','”','第二章','内容。'],pos:2,nativeOffset:0,chapters:[{pos:0,title:'一'},{pos:3,title:'二'}],readingPage:{page:1}};
assert(m.normalize(old));assert.deepEqual(old.paras,['第一章','“你好吗？”','第二章','内容。']);assert.equal(old.pos,1);assert.equal(old.nativeOffset,5);assert.equal(old.chapters[1].pos,2);assert(!old.readingPage);
console.log('PASS: unequal-length chapter seek, within-paragraph offsets, chapter boundaries, EPUB normalization, Unicode and old punctuation/bookmark migration');
