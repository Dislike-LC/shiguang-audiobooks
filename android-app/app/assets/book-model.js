(function(root){
  'use strict';
  const cache=new WeakMap();
  function model(book){
    if(cache.has(book))return cache.get(book);
    const paras=book.paras||[],starts=[0];
    for(const text of paras)starts.push(starts.at(-1)+text.length);
    const detected=[];
    paras.forEach((text,pos)=>{if(text.length<100&&/^(第[〇零一二三四五六七八九十百千万两兩\d]+[章节節回卷部篇]|chapter\s+[\divxlc]+\b)/i.test(text.trim())||text.length<100&&/^(序章|序言|前言|后记|後記|尾声|尾聲|引子|楔子)(?:$|[\s:：])/i.test(text.trim()))detected.push({title:text.trim(),pos});});
    const source=book.chapters?.length?book.chapters:detected;
    const chapters=source.filter(c=>Number.isInteger(c.pos)&&c.pos>=0&&c.pos<paras.length).map(c=>({title:String(c.title||'未命名章节').trim(),pos:c.pos})).sort((a,b)=>a.pos-b.pos).filter((c,i,a)=>!i||c.pos!==a[i-1].pos);
    if(!chapters.length||chapters[0].pos>0)chapters.unshift({title:chapters.length?'开篇':'正文',pos:0});
    chapters.forEach((c,i)=>{c.end=i+1<chapters.length?chapters[i+1].pos:paras.length;c.startChar=starts[c.pos];c.endChar=starts[c.end];});
    const result={paras,starts,chapters};cache.set(book,result);return result;
  }
  function index(book,pos=book.pos||0){const cs=model(book).chapters;let lo=0,hi=cs.length;while(lo+1<hi){const m=(lo+hi)>>1;if(cs[m].pos<=pos)lo=m;else hi=m;}return lo;}
  function progress(book){const m=model(book),i=index(book),c=m.chapters[i],pos=Math.max(c.pos,Math.min(c.end-1,book.pos||0)),offset=Math.max(0,Math.min(m.paras[pos]?.length||0,book.nativeOffset||0));return {chapter:c,index:i,count:m.chapters.length,fraction:book.done?1:(m.starts[pos]+offset-c.startChar)/Math.max(1,c.endChar-c.startChar)};}
  function target(book,fraction,chapterIndex=index(book)){
    const m=model(book),c=m.chapters[chapterIndex],f=Math.max(0,Math.min(1,fraction));
    const absolute=Math.min(c.endChar-1,c.startChar+Math.floor(f*(c.endChar-c.startChar)));
    let lo=c.pos,hi=c.end;while(lo+1<hi){const mid=(lo+hi)>>1;if(m.starts[mid]<=absolute)lo=mid;else hi=mid;}
    let offset=Math.max(0,absolute-m.starts[lo]);const text=m.paras[lo]||'';
    if(offset>0&&/[\uDC00-\uDFFF]/.test(text[offset]||''))offset--;
    return {pos:lo,offset};
  }
  // Repair punctuation fragments produced by older TXT sentence splitting, preserving bookmarks.
  function normalize(book){
    if(!Array.isArray(book.paras))return false;
    const paras=[],map=[],offsets=[];let changed=false;
    book.paras.forEach((text,i)=>{if(paras.length&&/^[”’」』）》】\s]+$/.test(text)){map[i]=paras.length-1;offsets[i]=paras.at(-1).length;paras[paras.length-1]+=text.trim();changed=true;}else{map[i]=paras.length;offsets[i]=0;paras.push(text);}});
    if(!changed)return false;
    const old=Math.max(0,Math.min(book.paras.length-1,book.pos||0));book.pos=map[old];book.nativeOffset=(book.nativeOffset||0)+offsets[old];
    if(book.chapters)book.chapters=book.chapters.map(c=>({...c,pos:map[c.pos]??0}));
    book.paras=paras;delete book.readingPage;delete book.readingAnchor;cache.delete(book);return true;
  }
  const api={model,index,progress,target,normalize};root.BookModel=api;if(typeof module!=='undefined')module.exports=api;
})(typeof window==='undefined'?globalThis:window);
