package com.lormusic.app.browser

import org.json.JSONObject

/** What the page has told about the field which is being filled. No text of a password is told, only that there is one. */
internal data class Field(val type: String, val mode: String, val hint: String, val previous: Boolean, val next: Boolean, val many: Boolean, val before: String, val name: String) {
    companion object {
        fun read(json: String): Field? = if (json.isBlank()) null else runCatching { JSONObject(json).let { Field(it.optString("t"), it.optString("m"), it.optString("k"), it.optBoolean("p"), it.optBoolean("n"), it.optBoolean("l"), it.optString("b"), it.optString("a")) } }.getOrNull()
    }
}
/** The page wants a day or a time. */
internal data class Moment(val type: String, val value: String, val min: String, val max: String) {
    companion object { fun read(json: String) = runCatching { JSONObject(json).let { Moment(it.getString("t"), it.optString("v"), it.optString("i"), it.optString("x")) } }.getOrNull() }
}

internal fun quoted(text: String): String = JSONObject.quote(text).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")

/**
 * Runs in the page. It tells which field has the caret, and types into it through the editor of the page itself, so that the page hears of every letter. Days and times are asked of the app and not of Android.
 */
internal val PAGE_SCRIPT = """(function(){
if(window.__ake)return;
function text(e){return !!e&&(e.isContentEditable||e.tagName==='TEXTAREA'||(e.tagName==='INPUT'&&!/^(button|submit|reset|checkbox|radio|file|image|range|color|hidden|date|time|month|week|datetime-local)$/.test(e.type)))&&!e.readOnly&&!e.disabled}
function deep(d){var a=(d||document).activeElement;while(a&&a.shadowRoot&&a.shadowRoot.activeElement)a=a.shadowRoot.activeElement;return a}
function all(){return Array.prototype.filter.call(document.querySelectorAll('input,textarea,[contenteditable]'),function(e){return text(e)&&e.getClientRects().length>0&&getComputedStyle(e).visibility!=='hidden'})}
function before(e){try{if(e.type==='password')return e.value?'*':'';if(e.isContentEditable){var s=getSelection();return s.anchorNode?String(s.anchorNode.textContent).slice(0,s.anchorOffset).slice(-60):''}var n=e.selectionStart;return String(e.value).slice(0,n==null?undefined:n).slice(-60)}catch(x){return ''}}
var last='';
function tell(){var e=deep(),o='';if(text(e)){var l=all(),i=l.indexOf(e);o=JSON.stringify({t:e.tagName==='INPUT'?e.type:'text',m:e.inputMode||'',k:e.enterKeyHint||'',a:(e.autocomplete||'')+' '+(e.name||'')+' '+(e.id||''),p:i>0,n:i>=0&&i<l.length-1,l:e.tagName==='TEXTAREA'||e.isContentEditable,b:before(e)})}if(o!==last){last=o;AkeHookPage.field(o)}}
var soon=0;function later(){clearTimeout(soon);soon=setTimeout(tell,40)}
['focusin','focusout','input','selectionchange','click'].forEach(function(n){document.addEventListener(n,later,true)});
var asked=null;
document.addEventListener('click',function(v){var e=v.composedPath?v.composedPath()[0]:v.target;if(e&&e.tagName==='INPUT'&&/^(date|time|datetime-local|month)$/.test(e.type)&&!e.readOnly&&!e.disabled){v.preventDefault();asked=e;e.blur();AkeHookPage.moment(JSON.stringify({t:e.type,v:e.value,i:e.min||'',x:e.max||''}))}},true);
window.__ake={
type:function(s){var e=deep();if(!text(e))return;if(!document.execCommand('insertText',false,s)){var p=Object.getOwnPropertyDescriptor(e.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype,'value');if(p){p.set.call(e,e.value+s);e.dispatchEvent(new InputEvent('input',{bubbles:true,data:s,inputType:'insertText'}))}}later()},
erase:function(){if(text(deep()))document.execCommand('delete');later()},
move:function(d){var e=deep();if(!text(e))return;if(e.isContentEditable)getSelection().modify('move',d<0?'backward':'forward','character');else try{var n=Math.max(0,Math.min(e.value.length,(d<0?e.selectionStart:e.selectionEnd)+d));e.setSelectionRange(n,n)}catch(x){}later()},
enter:function(){var e=deep();if(!text(e))return;var o={key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true,cancelable:true,composed:true},go=e.dispatchEvent(new KeyboardEvent('keydown',o));if(go)go=e.dispatchEvent(new KeyboardEvent('keypress',o));if(go){if(e.tagName==='TEXTAREA'||e.isContentEditable)document.execCommand('insertText',false,'\\n');else if(e.form)e.form.requestSubmit?e.form.requestSubmit():e.form.submit()}e.dispatchEvent(new KeyboardEvent('keyup',o));later()},
step:function(d){var l=all(),i=l.indexOf(deep())+d;if(l[i]){l[i].focus();l[i].scrollIntoView({block:'center',behavior:'smooth'})}later()},
show:function(){var e=deep();if(text(e))e.scrollIntoView({block:'center',behavior:'smooth'})},
done:function(){var e=deep();if(e&&e.blur)e.blur();later()},
set:function(v){var e=asked;if(!e)return;asked=null;Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set.call(e,v);e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}))}
};
later()})()"""

/** The keys for a field of a page. */
internal fun kindOf(f: Field): com.lormusic.app.keyboard.Kind { val k = com.lormusic.app.keyboard.Kind.TEXT; return when {
    f.type == "password" -> com.lormusic.app.keyboard.Kind.PASSWORD
    f.mode == "numeric" -> com.lormusic.app.keyboard.Kind.NUMBER; f.mode == "decimal" -> com.lormusic.app.keyboard.Kind.DECIMAL
    f.type == "tel" || f.mode == "tel" -> com.lormusic.app.keyboard.Kind.PHONE; f.type == "number" -> com.lormusic.app.keyboard.Kind.DECIMAL
    f.type == "email" || f.mode == "email" || Regex("(^|\\s)(username|email|identifier)").containsMatchIn(f.name) && f.type == "text" && !f.many -> com.lormusic.app.keyboard.Kind.EMAIL
    f.type == "url" || f.mode == "url" -> com.lormusic.app.keyboard.Kind.URL; f.type == "search" || f.mode == "search" -> com.lormusic.app.keyboard.Kind.SEARCH
    else -> k
} }

/** What was written into the field for the address: an address as it is, or a question for the search engine. */
internal fun addressOf(text: String): String {
    val t = text.trim(); if (Regex("https?://\\S+", RegexOption.IGNORE_CASE).matches(t)) return t
    // Whatever else has a scheme is not opened: javascript:, file:, intent:.
    return if (' ' !in t && Regex("([\\p{L}\\d-]+\\.)+\\p{L}{2,}(:\\d+)?([/?#]\\S*)?").matches(t)) "https://$t" else "https://www.google.com/search?q=" + java.net.URLEncoder.encode(t, "UTF-8")
}
/** The site as Safari names it. */
internal fun siteOf(url: String?): String = runCatching { java.net.URI(url ?: "").host.orEmpty().removePrefix("www.") }.getOrDefault("")

/** In WebKit a page speaks with the app through questions which nobody sees. It also tells where it is scrolled to and where it has gone without loading anew. */
internal const val KIT_SCRIPT = """(function(){
if(window.AkeHookPage)return;
function say(n,t){try{prompt('akehook:'+n,t)}catch(x){}}
window.AkeHookPage={field:function(t){say('field',t)},moment:function(t){say('moment',t)}};
var y=0,u=location.href,w=0;addEventListener('scroll',function(){if(!w)w=setTimeout(function(){w=0;var n=Math.round(scrollY);if(Math.abs(n-y)>28||n<24&&y>=24){y=n;say('scroll',String(n))}},120)},{passive:true});
setInterval(function(){if(location.href!==u){u=location.href;say('url',u)}},700);
})();"""
