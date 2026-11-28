(function(){
  var transfers=Object.create(null),queue=Promise.resolve();
  window.NativeImport={
    begin:function(id,name){transfers[id]={name:name,chunks:[],size:0};toast('正在读取《'+name+'》…');},
    chunk:function(id,base64){var t=transfers[id];if(!t)return;var raw=atob(base64),bytes=new Uint8Array(raw.length);for(var i=0;i<raw.length;i++)bytes[i]=raw.charCodeAt(i);t.chunks.push(bytes);t.size+=bytes.length;},
    end:function(id){var t=transfers[id];if(!t)return;delete transfers[id];queue=queue.then(function(){var bytes=new Uint8Array(t.size),offset=0;t.chunks.forEach(function(c){bytes.set(c,offset);offset+=c.length;});t.chunks=[];return importFiles([{name:t.name,size:t.size,arrayBuffer:function(){return Promise.resolve(bytes.buffer);}}]);}).catch(function(e){toast('导入失败：'+e.message);});return queue;},
    error:function(message,id){if(id)delete transfers[id];toast('导入失败：'+message);}
  };
  document.querySelector('#import').onclick=function(){NativeSpeech.chooseBooks();};
})();
