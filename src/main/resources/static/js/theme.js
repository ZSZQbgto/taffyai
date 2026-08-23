/* ============================================================
   taffy — 主题引擎 v3
   主题 = 「预设（身份/强调色）」×「明暗模式」。每个预设都有 light/dark 两套配色，
   用顶部一个按钮在明暗之间切换，选中的预设保持不变。
   在 <html> 上写入完整设计 token（CSS 变量），app.js 与 login.js 共用。
   ============================================================ */
window.TaffyTheme = (function(){
  'use strict';
  var KEY='taffy_theme_v3';

  // ---------- 预设：每项含 light/dark 两套 palette + 强调色 ----------
  var PRESETS = {
    blue: {
      name:'默认蓝', accent:'#0071e3',
      light:{ bg:'#f5f5f7', panel:'#ffffff', panel2:'#ffffff', panel3:'#ececee',
              fg:'#1d1d1f', text2:'#6e6e73', text3:'#86868b',
              border:'rgba(0,0,0,.12)', borderStrong:'rgba(0,0,0,.25)' },
      dark: { bg:'#0a0a0a', panel:'#141416', panel2:'#1e1e21', panel3:'#2a2a2e',
              fg:'#f5f5f7', text2:'#a1a1aa', text3:'#6e6e73',
              border:'rgba(255,255,255,.10)', borderStrong:'rgba(255,255,255,.22)' }
    },
    midnight: {
      name:'午夜蓝', accent:'#7c9bff',
      light:{ bg:'#eef1fb', panel:'#ffffff', panel2:'#f4f6fc', panel3:'#e2e7f5',
              fg:'#1c2340', text2:'#5a6a8a', text3:'#8a93b4',
              border:'rgba(80,100,180,.16)', borderStrong:'rgba(80,100,180,.30)' },
      dark: { bg:'#070b16', panel:'#0e1523', panel2:'#172034', panel3:'#232f4d',
              fg:'#e9effb', text2:'#9db0d0', text3:'#6a7b9a',
              border:'rgba(140,170,255,.14)', borderStrong:'rgba(140,170,255,.30)' }
    },
    forest: {
      name:'森绿', accent:'#34d399',
      light:{ bg:'#eef7f1', panel:'#ffffff', panel2:'#f2faf5', panel3:'#dff0e5',
              fg:'#0f2a20', text2:'#4a7a63', text3:'#7f9f8d',
              border:'rgba(30,140,90,.16)', borderStrong:'rgba(30,140,90,.30)' },
      dark: { bg:'#081010', panel:'#0f1c17', panel2:'#182b22', panel3:'#244337',
              fg:'#e9f5ed', text2:'#9dbeab', text3:'#6c8c7b',
              border:'rgba(120,255,180,.12)', borderStrong:'rgba(120,255,180,.26)' }
    },
    energy: {
      name:'活力橙', accent:'#ff8a3d',
      light:{ bg:'#fdf4ec', panel:'#ffffff', panel2:'#fff8f1', panel3:'#fae6d4',
              fg:'#3a1f0d', text2:'#8a5a35', text3:'#b08866',
              border:'rgba(180,100,40,.16)', borderStrong:'rgba(180,100,40,.30)' },
      dark: { bg:'#120b07', panel:'#1b130c', panel2:'#271c12', panel3:'#362817',
              fg:'#fdf2e8', text2:'#d4b69d', text3:'#9c7d63',
              border:'rgba(255,170,90,.14)', borderStrong:'rgba(255,170,90,.28)' }
    },
    cream: {
      name:'奶油', accent:'#c97636',
      light:{ bg:'#fbf6ee', panel:'#fffdf8', panel2:'#f6eee1', panel3:'#eee2ce',
              fg:'#3b3227', text2:'#8a7d6b', text3:'#ac9e88',
              border:'rgba(90,66,32,.14)', borderStrong:'rgba(90,66,32,.28)' },
      dark: { bg:'#171209', panel:'#221b10', panel2:'#2e2416', panel3:'#3d301e',
              fg:'#f3ece0', text2:'#c8b8a0', text3:'#9a8a70',
              border:'rgba(255,200,140,.14)', borderStrong:'rgba(255,200,140,.28)' }
    }
  };

  // ---------- 迁移：旧版存储 {kind:'preset', id:'dark'|'light'|'midnight'...} / {kind:'custom', base}
  function migrate(s){
    if(!s) return { kind:'preset', id:'blue', mode:'dark' };
    if(s.kind==='preset'){
      var id = s.id==='dark'||s.id==='light' ? 'blue' : (PRESETS[s.id]?s.id:'blue');
      // 旧默认模式：原有 dark 基调预设默认深色；light/cream 默认浅色
      var defMode = (s.id==='light'||s.id==='cream') ? 'light' : 'dark';
      return { kind:'preset', id:id, mode:s.mode || defMode };
    }
    if(s.kind==='custom'){
      return { kind:'preset', id:'blue', mode: (s.base==='light'?'light':'dark') };
    }
    return { kind:'preset', id:'blue', mode:'dark' };
  }

  function defaultState(){ return { kind:'preset', id:'blue', mode:'dark' }; }
  function load(){
    try{ var s=JSON.parse(localStorage.getItem(KEY)) || JSON.parse(localStorage.getItem('taffy_theme_v2'));
         return migrate(s); }
    catch(e){ return defaultState(); }
  }
  function save(s){ try{ localStorage.setItem(KEY, JSON.stringify(s)); localStorage.removeItem('taffy_theme_v2'); }catch(e){} }

  // ---------- 颜色工具 ----------
  function hexToRgb(hex){ var m=/^#?([0-9a-f]{6})$/i.exec((hex||'').trim()); if(!m) return null;
    var n=parseInt(m[1],16); return {r:(n>>16)&255,g:(n>>8)&255,b:n&255}; }
  function mix(base,target,t){ return { r:Math.round(base.r+(target.r-base.r)*t),
    g:Math.round(base.g+(target.g-base.g)*t), b:Math.round(base.b+(target.b-base.b)*t) }; }
  function rgb(a){ return 'rgb('+a.r+','+a.g+','+a.b+')'; }
  function rgba(a,alpha){ return 'rgba('+a.r+','+a.g+','+a.b+','+alpha+')'; }
  function softFrom(base,accent,alpha){ var b=hexToRgb(base),a=hexToRgb(accent);
    if(!b||!a) return 'rgba(0,113,227,.14)'; return rgba(mix(b,a,0.5),alpha); }

  // ---------- 解析：存储状态 → token ----------
  function resolve(state){
    state = state || load();
    var p = (state.kind==='preset' && PRESETS[state.id]) ? PRESETS[state.id]
          : (state.kind==='custom' ? null : PRESETS.blue);
    if(!p){ p = PRESETS.blue; }
    var mode = (state.mode==='light') ? 'light' : 'dark';
    var pal = p[mode];
    var accent = p.accent;
    var tokens = {};
    ['bg','panel','panel2','panel3','fg','text2','text3','border','borderStrong'].forEach(function(k){
      tokens[k]=pal[k];
    });
    tokens.mode = mode;
    tokens.accent = accent;
    tokens.accentSoft = softFrom(pal.bg, accent, 0.16);
    tokens._kind = 'preset';
    tokens._id = state.id;
    tokens._accent = accent;
    tokens._bg = pal.bg;
    tokens._palette = mode;
    return tokens;
  }

  // 写 token 到 <html>
  function apply(state){
    var t = resolve(state || load());
    var vs = document.documentElement.style;
    vs.setProperty('--bg', t.bg); vs.setProperty('--panel', t.panel); vs.setProperty('--panel-2', t.panel2);
    vs.setProperty('--panel-3', t.panel3); vs.setProperty('--fg', t.fg);
    vs.setProperty('--text2', t.text2); vs.setProperty('--text3', t.text3);
    vs.setProperty('--border', t.border); vs.setProperty('--border-strong', t.borderStrong);
    vs.setProperty('--accent', t.accent); vs.setProperty('--accent-soft', t.accentSoft);
    vs.setProperty('--accent-hover', t.accent+'cc');
    document.documentElement.setAttribute('data-theme', t.mode);
    document.documentElement.setAttribute('data-palette', t._id);
    return t;
  }

  function currentMode(){ return (load().mode==='light') ? 'light' : 'dark'; }
  function toggleMode(){
    var s=load(); s.mode = (s.mode==='light') ? 'dark' : 'light';
    save(s); apply(s); return s.mode;
  }
  function activePresetId(){ var s=load(); return (PRESETS[s.id]?s.id:'blue'); }

  return {
    KEY:KEY, PRESETS:PRESETS,
    load:load, save:save, resolve:resolve, apply:apply,
    currentMode:currentMode, toggleMode:toggleMode, activePresetId:activePresetId,
    currentName:function(){ var s=load(); return (PRESETS[s.id]?PRESETS[s.id].name:'自定义'); }
  };
})();
