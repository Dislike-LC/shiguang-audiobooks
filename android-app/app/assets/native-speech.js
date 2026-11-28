(function(){
  var current=null,sequence=0;
  window.__nativeSpeechRange=function(id,start,end){if(current&&current.id===id&&current.u.onboundary)current.u.onboundary({charIndex:start,charLength:end-start});};
  window.__nativeSpeechEvent=function(id,event){if(!current||current.id!==id)return;var u=current.u;current=null;if(event==='end'){if(u.onend)u.onend();}else if(u.onerror)u.onerror({error:'synthesis-failed'});};
  var bridge={getVoices:function(){return [{lang:'zh-CN',name:'安卓系统中文语音'}];},cancel:function(){current=null;NativeSpeech.stop();},speak:function(u){var id=String(++sequence);current={id:id,u:u};if(typeof NativeSpeech.speakStyled==='function')NativeSpeech.speakStyled(u.text,u.rate||1,u.pitch||1,id);else NativeSpeech.speak(u.text,u.rate||1,id);}};
  Object.defineProperty(window,'speechSynthesis',{value:bridge,configurable:true});
  window.SpeechSynthesisUtterance=function(text){this.text=text;this.rate=1;this.lang='zh-CN';};
})();
