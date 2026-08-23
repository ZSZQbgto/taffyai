(function(){
  const $=id=>document.getElementById(id);
  const msgs=$('msgs'), msgsInner=$('msgsInner'), input=$('input'), sendBtn=$('sendBtn'),
        sendLabel=$('sendLabel'), statusChip=$('statusChip'), statusText=$('statusText'),
        sessList=$('sessList'), topTitle=$('topTitle'), topSub=$('topSub'), topAv=$('topAv'),
        settingsOverlay=$('settingsOverlay');

  // ---------- JWT 认证（V6）：登录后由后端签发 token，所有请求经 Authorization 头发送，
  //            身份由后端校验，前端不再伪造 userId ----------
  const TOKEN_KEY='taffy_token_v1';
  function getToken(){ try{ return localStorage.getItem(TOKEN_KEY)||''; }catch(e){ return ''; } }
  function setToken(t){ try{ if(t) localStorage.setItem(TOKEN_KEY,t); else localStorage.removeItem(TOKEN_KEY); }catch(e){} }
  // 全局 fetch 拦截：为同源 API 自动附加 Bearer token
  (function(){
    const orig=window.fetch.bind(window);
    window.fetch=function(url,opts){
      opts=opts||{}; opts.headers=opts.headers||{};
      const t=getToken();
      if(t && !opts.headers['Authorization']){
        opts.headers['Authorization']='Bearer '+t;
      }
      return orig(url,opts);
    };
  })();

  // ---------- 状态 ----------
  const state={
    sessions:[],        // {id,title,msgs:[{role,text,html,time}]}
    cur:null,           // 当前 session id
    busy:false,
    streaming:false,
    size:'default', theme:'dark',
    codeHl:true, autoscroll:true,
    danmaku:true, danmakuDensity:'normal',
    user:null,          // 当前登录雏草姬 {code,nickname,hobbies,...} ; null=游客
    pendingRelay:null,  // 待确认的传话 {to,message}；用户确认后才投递
    inited:false,       // 是否已初始化会话（登录后才初始化）
    seq:0,
    view:'chat'         // 当前视图：'chat' 普通会话 / 'group' 雏草姬群
  };

  // 中英双语快捷：tt(key, params) 取文案、tl(key) 取文案数组（见 js/i18n.js）
  const tt=(k,p)=>TaffyI18n.t(k,p);
  const tl=k=>TaffyI18n.list(k);

  // 会话接口统一附带当前登录识别码（游客不带，单独归属游客会话）
  function convQuery(){
    const u=state.user;
    return (u && u.code) ? '?userId='+encodeURIComponent(u.code) : '';
  }

  // ---------- 用户（登录/注册） ----------
  // 登录态与登录/注册页共用 localStorage（键 taffy_user_v1），刷新/重启浏览器仍保持登录
  const USER_KEY='taffy_user_v1';
  function loadUser(){
    try{ const u=JSON.parse(localStorage.getItem(USER_KEY)); return u&&u.code?u:null; }catch(e){ return null; }
  }
  function saveUser(u){ if(u) localStorage.setItem(USER_KEY, JSON.stringify(u)); }
  // 恢复登录态（全局唯一入口）
  function restoreUser(){
    state.user=loadUser();
    return state.user;
  }
  // 更新侧边栏用户卡片（含在线状态点 + 退出登录按钮显示）
  function renderUser(){
    const u=state.user;
    $('userAv').textContent = u ? (u.nickname||tt('guestAv')).slice(0,1) : tt('guestAv');
    $('userName').textContent = u ? (u.nickname||tt('guestName')) : tt('notLoggedIn');
    $('userMail').textContent = u ? (u.nickname||tt('guestName')+' · '+u.code)+tt('editProfileMail') : tt('clickAuthMail');
    const onlineEl=$('userOnline');
    onlineEl.classList.toggle('on', !!u);
    onlineEl.title = u ? tt('online') : tt('offline');
    $('logoutBtn').classList.toggle('hidden', !u);   // 仅登录后显示退出登录
  }

  $('userArea').addEventListener('click',()=>{
    // 未登录 → 去登录页；已登录 → 打开个人信息模态框
    if(!state.user){ location.href='login.html'; return; }
    openProfile();
  });
  // 退出登录：通知后端离线 → 清除本地登录态 → 回到游客模式
  $('logoutBtn').addEventListener('click',async()=>{
    const u=state.user;
    if(u){
      try{
        await fetch('/api/users/'+encodeURIComponent(u.code)+'/offline',{method:'POST'});
      }catch(e){ /* 网络失败也不阻断本地退出 */ }
    }
    localStorage.removeItem(USER_KEY);
    setToken('');            // V6：退出时同时清除 JWT
    state.user=null;
    renderUser();
    toast(tt('logoutToast'));
    // 回到未登录：若当前会话为空则补发一条提醒登录的 taffy 风格消息
    const s=current();
    if(s && !s.msgs.length){
      appendMsg('assistant', tt('guestNotice'), tokenize(tt('guestNotice')));
    }
  });
  // 恢复/标记在线：登录态存在则向后端同步「在线」，用于状态存储与其他功能搭配
  function syncOnline(){
    const u=state.user;
    if(!u) return;
    fetch('/api/users/'+encodeURIComponent(u.code)+'/online',{method:'POST'})
      .then(()=>{ renderUser(); })
      .catch(()=>{});
  }

  // ---------- 个人信息模态框（登录后补全资料） ----------
  const profileOverlay=$('profileOverlay');
  const profileFields=['realName','gender','birthday','phone','email','city','occupation','constellation','bloodType','motto','selfIntro','hobbies'];
  function fieldInputId(k)          { return 'p'+k.charAt(0).toUpperCase()+k.slice(1); } // realName -> pRealName
  function openProfile(){
    const u=state.user; if(!u) return;
    $('profileCode').textContent = (u.nickname||tt('guestName'))+' · '+u.code;
    profileFields.forEach(k=>{ const el=$(fieldInputId(k)); if(el) el.value=u[k]||''; });
    profileOverlay.classList.remove('hidden');
  }
  function closeProfile(){ profileOverlay.classList.add('hidden'); }
  $('profileClose').addEventListener('click',closeProfile);
  profileOverlay.addEventListener('click',e=>{ if(e.target===profileOverlay) closeProfile(); });
  $('profileSave').addEventListener('click',async()=>{
    const u=state.user; if(!u) return;
    const body={};
    profileFields.forEach(k=>{ body[k]=($(fieldInputId(k)).value||'').trim(); });
    if(!body.realName && !body.gender && !body.birthday && !body.phone && !body.email && !body.city
       && !body.occupation && !body.constellation && !body.bloodType && !body.motto && !body.selfIntro
       && !body.hobbies){
      toast(tt('profileFillFirst')); return;
    }
    try{
      const res=await fetch('/api/users/'+encodeURIComponent(u.code),{method:'PUT',
        headers:{'Content-Type':'application/json'},body:JSON.stringify(body)});
      const data=await res.json();
      if(!res.ok){ toast(data.message||tt('profileSaveFail')); return; }
      state.user=data.user; saveUser(data.user); renderUser();
      closeProfile();
      toast(tt('profileSaved'));
    }catch(err){ toast(tt('profileSaveErr')+err.message); }
  });

  // ---------- 初始问候（taffy 先开口） ----------
  // 初始化：加载会话、记住上次所在对话、开启弹幕；问候由各会话顶部固定的 AI 问候栏承担
  function startInit(logged){
    initSessions().then(()=>{
      const s=current();
      startDanmaku();                             // 小菲弹幕默认开启
      if(!logged) updateStatus(tt('statusNotLogged'));
    });
  }

  // ---------- 轻量 Markdown 渲染器（转义防 XSS） ----------
  function esc(s){return s.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;')}
  // 反注入：剔除 SQL 注入特征与控制字符，作为发送前的纵深防御（与后端 sanitize 一致）
  function sanitizeInput(s){
    if(!s) return '';
    var t=String(s).replace(/[\x00-\x08\x0B\x0C\x0E-\x1F\x7F]/g,'');
    if(/['"`]|--|\/\*|;|union\s+(all\s+)?select|insert\s+into|delete\s+from|drop\s+table|alter\s+table|update\s|create\s+table|or\s+1=1|\b0x/i.test(t)){
      t=t.replace(/['"`]/g,"'").replace(/--|\/\*/g,' ').replace(/;/g,'，')
        .replace(/union\s+(all\s+)?select|insert\s+into|delete\s+from|drop\s+table|alter\s+table|update\s|create\s+table|\bor\s+1=1\b|\b0x/gi,' ');
    }
    return t;
  }
  function tokenize(src){
    // 代码块优先抽出
    const blocks=[];
    src=src.replace(/```(\w+)?\n?([\s\S]*?)```/g,(m,lang,code)=>{
      const id='CB'+(blocks.length);
      blocks.push({id,lang:lang||'',code:code.replace(/^\n|\n$/g,'')});
      return '\n\n'+id+'\n\n';
    });
    let html=esc(src);
    html=html.replace(/`([^`]+)`/g,'<code>$1</code>');
    // 行内
    html=html.replace(/\*\*([^*]+)\*\*/g,'<strong>$1</strong>');
    html=html.replace(/\*([^*]+)\*/g,'<em>$1</em>');
    // V5：Markdown 链接只放行安全 scheme，其余一律降级为纯文本，杜绝 javascript:/data: 等 XSS
    html=html.replace(/\[([^\]]+)\]\(([^)]+)\)/g,(m,t,ref)=>{
      if(/^(https?|mailto):/i.test(ref.trim()) ){
        return '<a href="'+ref.trim()+'" target="_blank" rel="noopener noreferrer nofollow">'+t+'</a>';
      }
      return t; // 不安全协议 → 不生成链接，仅保留文字
    });
    // 引用
    html=html.replace(/^&gt;\s?(.*)$/gm,'<blockquote>$1</blockquote>');
    // 标题
    html=html.replace(/^#{3}\s?(.*)$/gm,'<h3>$1</h3>');
    html=html.replace(/^#{2}\s?(.*)$/gm,'<h2>$1</h2>');
    html=html.replace(/^#{1}\s?(.*)$/gm,'<h1>$1</h1>');
    // 无序列表
    html=html.replace(/^[-*]\s+(.*)$/gm,'<li>$1</li>');
    html=html.replace(/(?:<li>.*<\/li>\n?)+/g,m=>'<ul>'+m+'</ul>');
    // 有序列表
    html=html.replace(/^\d+\.\s+(.*)$/gm,'<li>$1</li>');
    // 分隔线
    html=html.replace(/^---$/gm,'<hr>');
    // 段落
    html=html.split(/\n\n+/).map(p=>{
      p=p.trim();
      if(!p) return '';
      if(/^(<h[1-3]>|<ul>|<blockquote>|<hr>)/.test(p)) return p;
      return '<p>'+p.replace(/\n/g,'<br>')+'</p>';
    }).join('\n');
    // 还原代码块（带语言标签 + 复制按钮 + 简单高亮）
    blocks.forEach(b=>{
      const pre='<div class="code-head'+(b.lang?'':' only')+'"><span>'+esc(b.lang||'text')+'</span><button class="copy-code">复制</button></div><pre><code>'+highlight(b.code)+'</code></pre>';
      html=html.replace('<p>'+b.id+'</p>',pre).replace(b.id,pre);
    });
    return html;
  }
  function highlight(code){
    if(!state.codeHl) return esc(code);
    return esc(code)
      .replace(/(&quot;|&#39;|\"|')/g,'<span style="color:#6db3ff">$1</span>') // 偷懒高亮字符串
      .replace(/\b(function|return|const|let|var|if|else|for|while|import|export|class|new|async|await|try|catch|throw|static|typeof|=>)\b/g,'<span style="color:#ff7ab2">$1</span>')
      .replace(/\b(\d+)\b/g,'<span style="color:#ffd60a">$1</span>');
  }

  // ---------- 会话渲染 ----------
  async function newSession(mode){
    mode = mode==='super' ? 'super' : 'taffy';
    let s = {id:null, title: mode==='super'?tt('superName'):tt('newChatTitle'), mode, msgs:[]};
    try {
      const q = convQuery() ? convQuery()+'&mode='+mode : '?mode='+mode;
      const res = await fetch('/api/conversations'+q, {method:'POST'});
      s = await res.json();
      s.msgs = [];
      if(!s.mode) s.mode=mode;
    } catch(e){
      toast(tt('newSessionFail')+e.message);
      return;
    }
    state.sessions.push(s); state.cur=s.id;
    state.view='chat';
    saveCurConv();
    input.placeholder=mode==='super'?tt('phSuper'):tt('phTaffy');
    input.disabled=false; sendBtn.disabled=false;
    renderSidebar(); renderMsgs();
    updateStatus(tt('statusReady'));
  }
  // 记住当前对话：刷新/重启后回到同一对话
  const CUR_KEY='taffy_cur_v1';
  function saveCurConv(){ try{ localStorage.setItem(CUR_KEY, state.cur||''); }catch(e){} }
  // 初始化：从后端加载历史会话，并回到上次所在的对话；没有会话则不自动新建（显示纯欢迎页）
  async function initSessions(){
    try {
      const res = await fetch('/api/conversations'+convQuery());
      const list = await res.json();
      state.sessions = list.map(c => ({id:c.id, title:c.title, mode:c.mode||'taffy', msgs:[], loaded:false}));
    } catch(e){
      state.sessions = [];
    }
    if(state.sessions.length){
      let saved=null; try{ saved=localStorage.getItem(CUR_KEY); }catch(e){}
      const target = state.sessions.find(s=>s.id===saved) || state.sessions[0];
      state.cur = target.id;
      await loadSession(state.cur);
    } else {
      state.cur = null;
    }
    renderSidebar(); renderMsgs();
  }
  // 从后端加载某会话的消息历史
  async function loadSession(id){
    const s = state.sessions.find(x=>x.id===id);
    if(!s) return;
    if(s.loaded) return;
    try {
      const res = await fetch('/api/conversations/'+id+'/messages'+convQuery());
      const rows = await res.json();
      s.msgs = (rows||[]).map(m=>({
        id:'m'+(++state.seq),
        role: m.messageType==='USER'?'user':'assistant',
        text: m.content||'',
        html: m.messageType==='USER' ? null : tokenize(m.content||''),
        time: m.createdAt ? new Date(m.createdAt) : null
      }));
      s.loaded = true;
    } catch(e){
      toast(tt('loadMsgFail')+e.message);
    }
  }
  function renderSidebar(){
    // 保留最上方的「雏草姬群」固定项，只刷新下面的普通会话
    Array.from(sessList.children).forEach(e=>{ if(!(e.classList&&e.classList.contains('sess-group'))) e.remove(); });
    const groupEl=$('groupSess');
    groupEl && groupEl.classList.toggle('active', state.view==='group');
    state.sessions.forEach(s=>{
      const el=document.createElement('div');
      el.className='sess'+(state.view!=='group' && s.id===state.cur?' active':'');
      el.innerHTML='<span class="sess-av '+(s.mode==='super'?'super':'taffy')+'"></span><span class="sess-title">'+esc(s.title)+'</span><button class="del" title="'+esc(tt('dangerOk'))+'"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M3 6h18M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2m3 0v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6h14z"/></svg></button>';
      el.querySelector('.del').addEventListener('click',e=>{e.stopPropagation();delSession(s.id)});
      el.addEventListener('click',async ()=>{
        state.view='chat';
        input.placeholder=s.mode==='super'?tt('phSuper'):tt('phTaffy');
        input.disabled=false; sendBtn.disabled=false;
        state.cur=s.id; saveCurConv();
        renderSidebar();
        if(!s.loaded) await loadSession(s.id);
        renderMsgs(); updateTitle(s);
      });
      sessList.appendChild(el);
    });
    const cur=current(); if(cur) updateTitle(cur);
  }
  async function delSession(id){
    const t=state.sessions.find(s=>s.id===id);
    const ok=await confirmDialog(
      t?tt('delConfirm',{title:t.title}):tt('delConfirmAny'),
      {title:tt('delConfirmTitle'),danger:true});
    if(!ok) return;
    // 从后端删除会话（连同消息）
    try { await fetch('/api/conversations/'+id+convQuery(),{method:'DELETE'}); }
    catch(e){ toast(tt('delFail')+e.message); return; }
    state.sessions=state.sessions.filter(s=>s.id!==id);
    if(state.cur===id) state.cur=state.sessions.length?state.sessions[state.sessions.length-1].id:null;
    saveCurConv();
    renderSidebar(); renderMsgs();
  }
  function current(){return state.sessions.find(s=>s.id===state.cur)||null}
  function updateTitle(s){ if(s){topTitle.textContent=s.title; topSub.textContent=tt('msgsCount',{n:s.msgs.length, who:(s.mode==='super'?tt('superName'):tt('taffySub'))});} if(topAv) topAv.classList.add('hidden'); }

  // ---------- 消息渲染（markdown 安全注入） ----------
  // 依据当前视图/会话的人设模式，给 <html> 挂 data-conv（taffy/super）以切换头像等样式
  function applyConvStyle(){
    let conv = 'taffy';
    if(state.view==='chat'){
      const s=current();
      if(s && s.mode==='super') conv='super';
    }
    document.documentElement.setAttribute('data-conv', conv);
  }
  function renderMsgs(){
    applyConvStyle();
    if(state.view==='group'){ groupRender(); return; }
    const s=current(); msgsInner.innerHTML='';
    if(!s){ renderWelcome(); return; }          // 无会话 → 纯欢迎页
    renderGreeting(s);                          // 每条会话顶部固定问候（始终在顶部）
    s.msgs.forEach(m=>appendMsgEl(m));
    updateTitle(s);
  }
  // 顶部固定问候：在消息列表首部放一个 sticky 问候栏，消息再多也保持在顶部
  function renderGreeting(s){
    const el=document.createElement('div');
    el.className='empty greeting';
    el.dataset.role='greeting';
    const big = '<div class="big gif-big"></div>';   // 会话/greeting 始终用 taffy2.gif（taffy 头像），super 模式 CSS 切换为 taffy.gif
    el.innerHTML=big+'<h2 class="serif"></h2><div class="sub"></div>';
    if(s.greeting && s.greeting.title){ fillGreeting(el,s.greeting); }
    else{ fetchGreeting(s, function(w){ if(el.isConnected && w) fillGreeting(el,w); }); }
    msgsInner.appendChild(el);
  }
  // 无会话时的纯欢迎页（不含任何建议问题）
  function renderWelcome(){
    const mode='taffy';
    msgsInner.innerHTML='<div class="empty"><div class="big gif-big"></div><h2 class="serif"></h2><div class="sub"></div></div>';
    const el=msgsInner.querySelector('.empty');
    fetchGreeting({mode}, function(w){ if(w && el.isConnected){ el.querySelector('.serif').textContent=w.title; el.querySelector('.sub').textContent=w.sub; } });
  }
  // 拉取 AI 生成的 taffy 风格问候并填入；失败/断连时随机一句 taffy 出错提示（同一会话已缓存则不再重复请求）
  function fetchGreeting(s, cb){
    const mode=s.mode||'taffy';
    fetch('/ai/suggestions?mode='+encodeURIComponent(mode),{cache:'no-store'})
      .then(r=>r.json())
      .then(data=>{
        const w=(data&&!data.error)?data.welcome:null;
        if(w && w.title){ if(s.id){ s.greeting=w; } cb(w); }
        else cb({title:tt('greetThinking'), sub:errorGreetings()[Math.floor(Math.random()*errorGreetings().length)]});
      })
      .catch(()=>cb({title:tt('greetThinking'), sub:errorGreetings()[Math.floor(Math.random()*errorGreetings().length)]}));
  }
  function fillGreeting(el,w){
    if(!el||!w) return;
    const t=el.querySelector('.serif'), s2=el.querySelector('.sub');
    if(t&&w.title) t.textContent=w.title;
    if(s2&&w.sub) s2.textContent=w.sub;
  }
  // taffy 风格「出问题了」提示（出问题/断连时才用；按当前语言取，见 js/i18n.js 的 errGreet）
  function errorGreetings(){ return tl('errGreet'); }
  function fmtTime(){const d=new Date();return d.getHours()+':'+String(d.getMinutes()).padStart(2,'0')}
  function appendMsgEl(m){
    const s=current();
    const row=document.createElement('div');
    row.className='msg '+m.role;
    row.dataset.id=m.id;
    const av=document.createElement('div'); av.className='av'; av.textContent=m.role==='user'?tt('avYou'):'';
    const ctx=document.createElement('div'); ctx.className='ctx';
    const who=document.createElement('div'); who.className='who';
    who.innerHTML='<span class="nm">'+(m.role==='user'?tt('you'):'taffy')+'</span><span class="tm">'+fmtTime()+'</span>';
    const bubble=document.createElement('div'); bubble.className='bubble';
    if(m.role==='assistant'){
      const md=document.createElement('div'); md.className='md-body';
      md.innerHTML=m.html||'';
      bubble.appendChild(md);
      const act=document.createElement('div'); act.className='act';
      act.innerHTML='<button data-a="copy"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/></svg>'+esc(tt('copy'))+'</button>';
      act.querySelector('[data-a=copy]').addEventListener('click',()=>{navigator.clipboard.writeText(m.text);toast(tt('copied'))});
      bubble.appendChild(act);
    }else{
      bubble.textContent=m.text;
    }
    row.appendChild(av); ctx.appendChild(who); ctx.appendChild(bubble); row.appendChild(ctx);
    msgsInner.appendChild(row);
    if(state.autoscroll) msgs.scrollTop=msgs.scrollHeight;
  }

  // ---------- 发送 / 流式 ----------
  function appendMsg(role,text,html){
    const s=current(); const id='m'+(++state.seq);
    const m={id,role,text:text||'',html:html||null,time:Date.now()};
    if(s){
      s.msgs.push(m);
      if(role==='user' && s.msgs.filter(x=>x.role==='user').length===1){
        // 首条用户消息 -> 依据内容生成标题并持久化到后端
        s.title=(text||'').slice(0,20)||tt('newChatTitle');
        try{ fetch('/api/conversations/'+s.id+'/title'+convQuery(),{method:'POST',
          headers:{'Content-Type':'application/json'},body:JSON.stringify({title:s.title})}); }catch(e){}
      }
      renderSidebar();
    }
    appendMsgEl(m); updateTitle(s);
    return m;
  }

  // ---------- 传话（taffy 代发） ----------
  // 识别「给 X 号（雏草姬）带话/发消息/说：内容」「告诉 X 号：内容」类意图；返回 {to, message} 或 null。
  function parseRelay(q){
    // 目标：任意「X 号」（不必带「雏草姬」三字）
    const to = (q.match(/(?:第?)([0-9０-９]+)\s*号(?:雏草姬)?/)||[])[1];
    if(!to) return null;
    // 必须有「发送动作」动词才视为传话，避免「18号地铁真挤」这类普通聊天被误触发
    const ACT = /给|帮|帮我|把|跟|告诉|转告|捎|带|发|说|带句话|带话|发个消息|发消息|传个话|传话|说一下|知会|通知/;
    if(!ACT.test(q)) return null;
    let body='';
    // ① 取到「:：」之后作为内容（给18号说：你好 → 你好）
    const ck = q.indexOf('：')>=0 ? q.indexOf('：') : q.indexOf(':');
    if(ck<0){
      // ② 无冒号：取「X号/雏草姬/说」之后的剩余文本（给18号说你好 → 你好；给18号你好 → 你好）
      const m2=q.match(/(?:[0-9０-９]+\s*号\s*(?:雏草姬)?)(?:\s*(?:带句话|带话|发个消息|发消息|传个话|传话|说一下|告诉|说|发|带|给|捎|通知))?\s*([\s\S]+)$/);
      if(m2) body=m2[1].trim();
    } else {
      body = q.slice(ck+1).trim();
    }
    // 剔除纯标点/空内容
    const core = (body||'').replace(/[，。！？!?~～→\s]/g,'');
    if(!core) return null;
    // 剃掉内容行首可能残留的顿号/逗号（如「带句话，明天见」→「明天见」）
    body = body.replace(/^[，、．。.\s]+/, '').trim();
    return {to, message: body};
  }
  // 追加一条 taffy 的完成/通知消息（带渲染）
  function appendResult(text){
    const a=appendMsg('assistant',text); a.pending=false;
    const row=msgsInner.querySelector('.msg[data-id="'+a.id+'"]');
    if(row && row.querySelector('.md-body')) row.querySelector('.md-body').innerHTML=tokenize(text);
    const s2=current();
    if(s2){const mm=s2.msgs.find(x=>x.id===a.id); if(mm){mm.html=tokenize(text); mm.text=text;}}
    return a;
  }
  // AI 判断是否传话意图：调 /ai/relay/intent，返回 {isRelay,to,message} 或 null（失败回退前端正则）
  async function relayIntent(q){
    try{
      const res=await fetch('/ai/relay/intent',{method:'POST',headers:{'Content-Type':'application/json'},
        body:JSON.stringify({text:q, from:state.user?state.user.code:''})});
      const data=await res.json().catch(()=>null);
      if(data && data.isRelay===true){
        if(!data.to || !data.message) return null;
        return {isRelay:true, to:String(data.to), message:String(data.message)};
      }
      return null;
    }catch(e){
      // 后端/AI 不可用时回退前端正则直接判定（仍走确认流程）
      const p=parseRelay(q);
      return p ? {isRelay:true, to:p.to, message:p.message} : null;
    }
  }
  // 用户确认后真正投递
  async function doRelayFinal(to, message){
    const a=appendMsg('assistant',tt('relayPending')); a.pending=true;
    try{
      const from=state.user?state.user.code:'';
      const res=await fetch('/ai/relay?from='+encodeURIComponent(from)+'&to='+encodeURIComponent(to)+'&message='+encodeURIComponent(message),
        {method:'POST',headers:{'Accept':'application/json'}});
      const data=await res.json().catch(()=>({}));
      if(!res.ok){
        fail(a,msgsInner.querySelector('.msg[data-id="'+a.id+'"]'), data.message||tt('relayFailHttp',{status:res.status})); return;
      }
      const text = data.relayed
        ? tt('relayDone',{message,to,relayed:data.relayed})
        : (data.message||tt('relayDoneShort'));
      a.text=text; a.pending=false;
      const row=msgsInner.querySelector('.msg[data-id="'+a.id+'"]');
      if(row){ row.querySelector('.md-body').innerHTML=tokenize(text); row.classList.remove('cursor'); }
      const s2=current();
      if(s2){const mm=s2.msgs.find(x=>x.id===a.id); if(mm){mm.html=tokenize(text); mm.text=text;}}
    }catch(e){
      fail(a,msgsInner.querySelector('.msg[data-id="'+a.id+'"]'),tt('relayBackendDown'));
    }
  }

  async function send(){
    if(state.view==='group'){ return sendGroupMsg(); }
    const s=current(); if(!s) return;
    let q=input.value.trim();
    if(!q||state.busy) return;
    q=sanitizeInput(q);                       // 反注入：发送前清洗
    if(!q) return;
    state.busy=true; setBusy(true); input.value='';
    appendMsg('user',q);

    // ---- 阶段一：处理「待确认传话」的回应 ----
    if(state.pendingRelay){
      const pending=state.pendingRelay; state.pendingRelay=null;
      if(/^(确认|确认发送|发送|发|好吧|好|嗯|行|对|同意|可以|yes|y|ok|confirm|send|sure)/i.test(q)){
        await doRelayFinal(pending.to, pending.message);
        state.busy=false; setBusy(false); input.focus();
        return;
      }
      if(/^(不|不要|取消|取消发送|别|算了|算了不|关|pass|no|cancel)/i.test(q)){
        appendResult(tt('relayCancelOk'));
        state.busy=false; setBusy(false); input.focus();
        return;
      }
      // 未确认也未拒绝：视为新一轮普通提问，往下走
    }

    // ---- 阶段二：AI 判断「是否传话意图」→ 确认后再发 ----
    if(state.user){
      const judged = await relayIntent(q);
      if(judged && judged.isRelay){
        // AI 判定为传话 → 发确认通知，暂不投递
        state.pendingRelay = {to: judged.to, message: judged.message};
        appendResult(tt('relayConfirmAsk',{to:judged.to,message:judged.message}));
        state.busy=false; setBusy(false); input.focus();
        return;
      }
    }
    // 以下走普通流式对话（原文保留）
    // 仅「无法连接」类错误才自动重试（fetch 网络异常 / 连接中途断开）；
    // 服务器返回明确 HTTP 错误码（4xx/5xx）或内容问题不重试，直接提示。
    const MAX_RETRIES=3, RETRY_DELAY=1200;
    let retried=0;
    for(;;){
      const a=appendMsg('assistant',''); a.pending=true;
      const row=msgsInner.querySelector('.msg[data-id="'+a.id+'"]');
      row.classList.add('cursor');
      let buf='', hasAny=false;
      let httpErr=null, connErr=null;
      try{
        const cid = (current()||{}).id||'default';
        const u = state.user ? '&userId='+encodeURIComponent(state.user.code) : '';
        const mode = (current()||{}).mode==='super' ? '&mode=super' : '';
        const res=await fetch('/ai/chat/stream?q='+encodeURIComponent(q)+'&conversationId='+encodeURIComponent(cid)+u+mode,
          {method:'POST',headers:{'Accept':'text/event-stream'}});
        if(!res.ok || !res.body){ httpErr=res.status||0; }
        else{
          try{
            const reader=res.body.getReader(), decoder=new TextDecoder(); let acc='';
            while(true){
              const {done,value}=await reader.read();
              if(done) break;
              acc+=decoder.decode(value,{stream:true});
              const lines=acc.split('\n'); acc=lines.pop();
              for(const line of lines){
                const t=line.trim();
                if(t.startsWith('data:')){
                  const d=t.slice(5).trim();
                  if(d==='[DONE]') continue;
                  if(d && d!=='undefined'){ buf+=d; hasAny=true; }
                }
              }
              if(hasAny) updateLive(a,row,buf);
            }
            if(acc){const t=acc.replace(/^data:/,'').trim(); if(t&&t!=='[DONE]'&&t!=='undefined'){buf+=t;hasAny=true}}
          }catch(e){ connErr=e; }   // 连接中途断开 → 连接类错误，可重试
        }
      }catch(e){ connErr=e; }       // fetch 网络异常 → 连接类错误，可重试

      if(connErr===null && httpErr===null){
        // 已成功收到完整流：按内容是否为空收尾，不再重试
        if(!hasAny||!buf.trim()){ fail(a,row,tt('emptyResponse')); }
        else{
          a.text=buf; a.pending=false;
          row.querySelector('.md-body').innerHTML=tokenize(buf);
          const s2=current();
          if(s2){const mm=s2.msgs.find(x=>x.id===a.id); mm.html=tokenize(buf); mm.text=buf;}
        }
        row.classList.remove('cursor');
        break;
      }
      if(httpErr!==null){
        // 服务器明确报错：不自动重试
        console.error('HTTP '+httpErr);
        fail(a,row,tt('httpFail',{status:httpErr}));
        row.classList.remove('cursor');
        break;
      }
      // 连接类错误：可自动重试
      console.error('连接失败', connErr);
      const s1=current();
      if(s1){ s1.msgs=s1.msgs.filter(x=>x.id!==a.id); }
      row.remove();
      if(retried<MAX_RETRIES){
        retried++;
        toast(tt('retryToast',{n:retried,max:MAX_RETRIES}));
        await new Promise(resolve=>setTimeout(resolve, RETRY_DELAY*retried));
        continue;
      }
      // 重试次数耗尽：补一条最终的失败提示，不再自动重试
      const fa=appendMsg('assistant',tt('connFailFinal'), esc(tt('connFailFinal')));
      const frow=msgsInner.querySelector('.msg[data-id="'+fa.id+'"]');
      if(frow) frow.classList.remove('cursor');
      break;
    }
    state.busy=false; setBusy(false); recalcTitle(); input.focus();
  }
  function updateLive(a,row,buf){
    const md=row.querySelector('.md-body'); md.innerHTML=tokenize(buf);
    if(state.autoscroll) msgs.scrollTop=msgs.scrollHeight;
  }
  function fail(a,row,txt){
    a.pending=false; a.text=txt; a.html=esc(txt);
    row.querySelector('.md-body').innerHTML=esc(txt); row.classList.remove('cursor');
  }
  // 复制代码块（事件委托，不依赖 id，避免多消息重复）
  function copyFrom(btn){
    const head=btn.closest('.code-head');
    if(!head){ toast(tt('noCodeBlock')); return; }
    const code=(head.nextElementSibling||{}).querySelector?.('code')?.textContent||'';
    navigator.clipboard.writeText(code).then(()=>toast(tt('codeCopied'))).catch(()=>toast(tt('copyFail')));
  }
  function recalcTitle(){
    const s=current(); if(s){ s.title=(s.msgs.find(m=>m.role==='user')?.text||tt('newChatTitle')).slice(0,20); renderSidebar(); updateTitle(s);}
  }
  // 复制按钮事件委托（document 级，兼容动态渲染的代码块）
  document.addEventListener('click',e=>{
    const btn=e.target.closest('.copy-code');
    if(btn) copyFrom(btn);
  });

  // ---------- 状态 ----------
  function setBusy(on){
    sendBtn.disabled=on;
    if(on) sendLabel.innerHTML='<span class="spinner"></span>'; else sendLabel.innerHTML='<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M22 2L11 13M22 2l-7 20-4-9-9-4 20-7z"/></svg>';
    statusChip.classList.toggle('busy',on);
    statusText.textContent=on?tt('statusGenerating'):tt('statusReady');
  }
  function updateStatus(t){ statusText.textContent=t; }

  // toast
  let toastTimer;
  function toast(msg){
    let t=document.querySelector('.toast');
    if(!t){t=document.createElement('div');t.className='toast';document.body.appendChild(t);
      const st=document.createElement('style'); if(!document.getElementById('toastStyle')){st.id='toastStyle';st.textContent='.toast{position:fixed;bottom:80px;left:50%;transform:translateX(-50%);background:var(--panel-3);color:var(--fg);padding:9px 16px;border-radius:8px;font-size:13px;z-index:99;box-shadow:0 8px 24px rgba(0,0,0,.35);opacity:0;transition:opacity .3s;pointer-events:none;border:1px solid var(--border)}';document.head.appendChild(st);}}
    t.textContent=msg; t.style.opacity=1; clearTimeout(toastTimer);
    toastTimer=setTimeout(()=>t.style.opacity=0,1600);
  }

  // ---------- 通用确认模态框（替代浏览器原生 confirm） ----------
  // confirmModal DOM 元素（在 index.html 中定义）
  const confirmModal=$('confirmModal'),
        confirmTitle=$('confirmTitle'),
        confirmMsg=$('confirmMsg'),
        confirmOk=$('confirmOk'),
        confirmCancel=$('confirmCancel'),
        confirmClose=$('confirmClose');
  let _confirmResolver=null;   // 当前待决的 Promise resolve
  function confirmShow(){
    confirmModal.classList.remove('hidden');
    confirmOk.focus();
  }
  function confirmHide(result){
    confirmModal.classList.add('hidden');
    if(_confirmResolver){ _confirmResolver(result); _confirmResolver=null; }
  }
  /**
   * 统一确认对话框，返回 Promise<boolean>。
   * @param {string} message 提示内容
   * @param {object} [opts]  {title='确认', danger=boolean 是否红色危险按钮}
   */
  function confirmDialog(message, opts){
    opts=opts||{};
    confirmTitle.textContent=opts.title||tt('confirmTitle');
    confirmMsg.textContent=message||tt('confirmDefault');
    confirmOk.textContent=opts.okText||(opts.danger?tt('dangerOk'):tt('ok'));
    confirmOk.classList.toggle('danger', !!opts.danger);
    confirmShow();
    return new Promise(resolve=>{ _confirmResolver=resolve; });
  }
  confirmOk.addEventListener('click',()=>confirmHide(true));
  confirmCancel.addEventListener('click',()=>confirmHide(false));
  confirmClose.addEventListener('click',()=>confirmHide(false));
  confirmModal.addEventListener('click',e=>{ if(e.target===confirmModal) confirmHide(false); });
  // Esc 键关闭
  document.addEventListener('keydown',e=>{
    if(e.key==='Escape' && _confirmResolver) confirmHide(false);
  });

  // ---------- 事件 ----------
  sendBtn.addEventListener('click',()=>send());
  input.addEventListener('keydown',e=>{if(e.key==='Enter'&&!e.shiftKey){e.preventDefault();send()}});
  input.addEventListener('input',()=>{input.style.height='auto';input.style.height=Math.min(input.scrollHeight,150)+'px'});
  $('newChatBtn').addEventListener('click',()=>{
    const m=$('newChatMenu'); m.classList.toggle('hidden');
  });
  $('newChatMenu').addEventListener('click',async e=>{
    const item=e.target.closest('.ncm-item'); if(!item) return;
    $('newChatMenu').classList.add('hidden');
    await newSession(item.dataset.mode||'taffy');
  });
  document.addEventListener('click',e=>{
    const m=$('newChatMenu');
    if(m && !e.target.closest('.new-chat-wrap')) m.classList.add('hidden');
  });
  // 点击任何地方的 taffy 头像 → 跳转到 taffy 的 B 站空间
  const TAFFY_SPACE='https://space.bilibili.com/1265680561';
  const TAFFY_AV_SELECTOR=[
    '.brand-logo',
    '.ncm-av.taffy',
    '.sess-av.taffy',
    '#topAv',
    '.group-icon',
    '.empty .big.gif-big',
    '.msg.assistant .av',
    '.group-msg.taffy .g-av'
  ].join(',');
  document.addEventListener('click',e=>{
    const el=e.target.closest(TAFFY_AV_SELECTOR);
    if(!el) return;
    // 超级小菲模式下助手头像是 taffy.gif，仍是 taffy，照常跳转
    e.preventDefault(); e.stopPropagation();
    window.open(TAFFY_SPACE,'_blank','noopener');
  });
  $('settingsItem').addEventListener('click',()=>settingsOverlay.classList.remove('hidden'));
  $('settingsClose').addEventListener('click',()=>settingsOverlay.classList.add('hidden'));
  settingsOverlay.addEventListener('click',e=>{if(e.target===settingsOverlay)settingsOverlay.classList.add('hidden')});
  $('exportBtn').addEventListener('click',()=>{
    const s=current(); if(!s||!s.msgs.length) return toast(tt('exportNone'));
    const txt=s.msgs.map(m=>(m.role==='user'?tt('you'):'taffy')+': '+m.text).join('\n\n');
    const blob=new Blob(['# '+s.title+'\n\n'+txt],{type:'text/markdown'});
    const url=URL.createObjectURL(blob);const a=document.createElement('a');a.href=url;a.download=s.title+'.md';a.click();URL.revokeObjectURL(url);toast(tt('exportDone',{file:s.title+'.md'}));
  });
  $('sizeSeg').addEventListener('click',e=>{const b=e.target.closest('button');if(!b)return;state.size=b.dataset.v;
    document.querySelectorAll('#sizeSeg button').forEach(x=>x.classList.toggle('active',x===b));
    const scale={compact:'13px',default:'14.5px',comfortable:'16px'};
    document.querySelectorAll('.msg .bubble').forEach(x=>x.style.fontSize=scale[state.size]);
    toast(tt('fontSizeSet',{v:{compact:tt('sizeCompact'),default:tt('sizeDefault'),comfortable:tt('sizeComfortable')}[state.size]}));
  });
  $('hlSwitch').addEventListener('click',function(){this.classList.toggle('on');state.codeHl=this.classList.contains('on');renderMsgs();});
  $('autoscrollSwitch').addEventListener('click',function(){this.classList.toggle('on');state.autoscroll=this.classList.contains('on')});

  // ---------- 小菲弹幕设置 ----------
  const DANMAKU_KEY='taffy_danmaku_v1';
  // 保存弹幕偏好并同步到开关/密度分段控件
  function saveDanmakuPrefs(){
    try{ localStorage.setItem(DANMAKU_KEY, JSON.stringify({
      on:state.danmaku, density:state.danmakuDensity
    })); }catch(e){}
  }
  function loadDanmakuPrefs(){
    let p={}; try{ p=JSON.parse(localStorage.getItem(DANMAKU_KEY)||'{}')||{}; }catch(e){}
    if(typeof p.on==='boolean') state.danmaku=p.on;
    if(['low','normal','high'].includes(p.density)) state.danmakuDensity=p.density;
  }
  function syncDanmakuControls(){
    $('danmakuSwitch') && $('danmakuSwitch').classList.toggle('on', state.danmaku);
    if($('danmakuDensitySeg')) document.querySelectorAll('#danmakuDensitySeg button').forEach(b=>b.classList.toggle('active', b.dataset.v===state.danmakuDensity));
  }
  $('danmakuSwitch').addEventListener('click',function(){
    this.classList.toggle('on'); state.danmaku=this.classList.contains('on'); saveDanmakuPrefs();
    if(state.danmaku){ startDanmaku(); toast(tt('danmakuOn')); }
    else{ stopDanmaku(); toast(tt('danmakuOff')); }
  });
  $('danmakuDensitySeg').addEventListener('click',e=>{
    const b=e.target.closest('button'); if(!b) return;
    state.danmakuDensity=b.dataset.v; saveDanmakuPrefs(); syncDanmakuControls();
    resumeDanmakuFlow();   // 密度切换：屏幕上的弹幕不动，只影响后续新出现的弹幕
    toast(tt('densityToast',{v:{low:tt('densityLow'),normal:tt('densityNormal'),high:tt('densityHigh')}[state.danmakuDensity]}));
  });
  $('memClearBtn').addEventListener('click',async function(){
    const s=current();
    if(!s){ return toast(tt('noActiveSess')); }
    try{
      await fetch('/ai/memory/clear?conversationId='+encodeURIComponent(s.id),{method:'POST'});
      s.msgs=[]; renderMsgs();
      toast(tt('memCleared'));
    }catch(e){ toast(tt('memClearFail')+e.message); }
  });
  $('clearAllBtn').addEventListener('click',async()=>{
    if(!state.sessions.length){ toast(tt('noSessClear')); return; }
    const ok=await confirmDialog(tt('clearAllConfirm'),{title:tt('clearAllTitle'),danger:true,okText:tt('clearOk')});
    if(!ok) return;
    for(const s of state.sessions){
      try{ await fetch('/api/conversations/'+s.id+convQuery(),{method:'DELETE'}); }catch(e){}
    }
    state.sessions=[];
    state.cur=null; saveCurConv();
    renderSidebar(); renderMsgs();
    settingsOverlay.classList.add('hidden');
    toast(tt('allCleared'));
  });
  // 侧栏移动端
  $('burgerBtn').addEventListener('click',()=>{$('sidebar').classList.add('open');$('sidebarBackdrop').classList.add('show')});
  $('sidebarBackdrop').addEventListener('click',()=>{$('sidebar').classList.remove('open');$('sidebarBackdrop').classList.remove('show')});

  // ---------- 主题：预设 × 明暗（与登录页共用，见 js/theme.js） ----------
  const TT=TaffyTheme;                       // 全局主题引擎
  // 刷新明暗切换按钮图标（深色显示月亮，浅色显示太阳）
  function renderThemeIcon(){
    const icon=document.getElementById('themeToggleIcon'); if(!icon) return;
    const sun='<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></svg>';
    const moon='<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/></svg>';
    icon.innerHTML = TT.currentMode()==='light' ? sun : moon;
  }
  function applyTheme(stateObj){ TT.apply(stateObj); renderThemeIcon(); }
  // 刷新设置面板：预设选中态 + 模式分段
  function renderThemePick(){
    const activeId=TT.activePresetId();
    document.querySelectorAll('#themePick .preset').forEach(b=>b.classList.toggle('active',b.dataset.id===activeId));
    const mode=TT.currentMode();
    document.querySelectorAll('#modeSeg button').forEach(b=>b.classList.toggle('active',b.dataset.v===mode));
    // 兼容旧版自定义控件，保留隐藏态以免残留引用报错
    const cf=document.getElementById('customFields'); if(cf) cf.classList.add('hidden');
  }
  // 预设点击：保留当前明暗模式，切换预设身份
  document.getElementById('themePick').addEventListener('click',e=>{
    const b=e.target.closest('.preset'); if(!b) return;
    const id=b.dataset.id;
    const state={kind:'preset', id:id, mode:TT.currentMode()};
    TT.save(state); applyTheme(state); renderThemePick();
    toast(tt('themeChanged',{name:tt('preset.'+id)}));
  });
  // 模式分段：明/暗切换
  document.getElementById('modeSeg').addEventListener('click',e=>{
    const b=e.target.closest('button'); if(!b) return;
    const mode=b.dataset.v; const st=TT.load(); st.mode=mode;
    TT.save(st); applyTheme(st); renderThemePick();
    toast(mode==='light'?tt('modeLightOn'):tt('modeDarkOn'));
  });
  // 顶部明暗切换按钮
  document.getElementById('themeToggleBtn').addEventListener('click',()=>{
    TT.toggleMode(); renderThemeIcon(); renderThemePick();
    toast(TT.currentMode()==='light'?tt('modeLightShort'):tt('modeDarkShort'));
  });

  // ================= 小菲弹幕模块（常驻弹幕墙） =================
  // 规则：进页面即从右向左逐渐出现；按密度保持屏幕上 5~20 条「小菲XXXX：句子」；
  // 内容 80% 本地 txt/taffy.txt 短句池随机取，另每 20~30 秒向后端要一句 AI 生成的同风格短句混入。
  const danmakuLayer=$('danmakuLayer');
  const DANMAKU_TXT='/txt/taffy.txt';
  let xiaofeiTimer=null, aiTimer=null;
  let danmakuPool=[];            // 本地短句池（解析自 txt/taffy.txt）
  let xiaofeiNums=[];            // 预生成的小菲四位编号池
  let aiFetching=false;          // AI 生成一句中（防并发）
  let danmakuStarting=false;     // 启动锁：避免 await 加载期间被重复调用

  // 三位/四位随机编号池：预生成一批用，避免每条都重算
  function genXiaofeiNums(n){
    const arr=[];
    for(let i=0;i<n;i++){
      let code=String(Math.floor(1000+Math.random()*9000));   // 1000~9999
      if(code.length>4) code=code.slice(-4);
      arr.push(code);
    }
    return arr;
  }

  // 解析 txt/taffy.txt：按行读取，跳过块标题行（含中文括号“（N条）”字样）与空行，去掉每条结尾换行
  function parseDanmakuLines(raw){
    return raw.split(/\r?\n/)
      .map(s=>s.trim())
      .filter(s=> s && s.length<=30 && !/^[^!?。！？]*（\d+条）$/.test(s) )
      .filter(s=> !/（\d+条）$/.test(s) );
  }

  // 异步加载本地短句池（失败时用内置兜底）
  async function loadDanmakuPool(){
    try{
      const res=await fetch(DANMAKU_TXT);
      if(res.ok){
        const raw=await res.text();
        const lines=parseDanmakuLines(raw);
        if(lines.length) danmakuPool=lines;
      }
    }catch(e){/* 忽略 */ }
    if(!danmakuPool.length){
      danmakuPool=['关注永雏塔菲谢谢喵~','taffy超乖的好不好喵~','你倒是理理taffy呀喵~','塔语十级你过了没喵~','乖雏草姬听taffy话喵~','今天也塔里塔气喵~','晚安taffy爱你喵~'];
    }
  }

  // 按「密度」返回弹幕墙的条数上限（仅作泊位上限，不做强制清零，靠自然滚出平衡）
  function danmakuCap(){
    const d=state.danmakuDensity||'normal';
    return d==='high' ? 22 : d==='low' ? 6 : 14;
  }
  // 按「密度」返回弹幕的生成间隔（毫秒）：间隔越小越密集
  function danmakuSpawnMs(){
    const d=state.danmakuDensity||'normal';
    return d==='high' ? 950 : d==='low' ? 2500 : 1500;
  }

  // 从池子里取一条随机弹幕文案
  function randomDanmakuText(){
    if(!danmakuPool.length) return '关注taffy变幸运喵~';
    return danmakuPool[Math.floor(Math.random()*danmakuPool.length)];
  }

  // 生成一条小菲弹幕 DOM：从右侧缓缓进入，横穿到左侧淡出后自毁（一次性滚动，衔接自然）。
  // prefilled=true 时用「负数延迟但幅度 < 时长」模拟已滚到中途：既避免开场全空，
  // 又保证动画始终处于进行中，不会出现「DOM 里却在右边缘不可见→突然出现」。
  function spawnDanmaku(text, prefilled){
    const layer=danmakuLayer;
    const el=document.createElement('span');
    el.className='danmaku d'+Math.floor(Math.random()*5);
    const code=xiaofeiNums.length ? xiaofeiNums[Math.floor(Math.random()*xiaofeiNums.length)] : '1000';
    el.textContent=tt('danmakuLine',{code,text});
    // 纵向散落在整个高度上（2%~82%），避免叠在一排
    el.style.top=(2+Math.random()*80)+'%';
    // 每条滚动时长不同（8~18s），形成错落的节奏
    const duration=8+Math.random()*10;
    el.style.animationDuration=duration.toFixed(2)+'s';
    if(prefilled){
      // 负数延迟幅度取 [0, 时长) 之间，保证一进页面就“已滚到中途”
      el.style.animationDelay=(-(Math.random()*duration)).toFixed(2)+'s';
    }
    // 滚动播放一次结束后自毁：左侧 opacity:0 天然把“消失”做成淡出，remove 时已不可见、无骤减
    el.addEventListener('animationend',()=>el.remove());
    layer.appendChild(el);
    return el;
  }

  // 周期性生成：数量到上限就停手（不强制删），等待旧弹幕自然滚出，疏密平滑变化
  let lastDanmakuSpawn=0;   // 上次生成时间戳，用于按间隔节流
  function spawnCycle(){
    if(!state.danmaku) return;
    const live=Array.from(danmakuLayer.querySelectorAll('.danmaku'));
    if(live.length>=danmakuCap()) return;
    const now=performance.now();
    if(now-lastDanmakuSpawn<danmakuSpawnMs()) return;
    lastDanmakuSpawn=now;
    spawnDanmaku(randomDanmakuText());
  }

  // 开启/调密时预铺/补铺：用负数延迟把一条条弹幕分散到“中途”各位置，衔接自然
  function topupDanmaku(){
    const cap=danmakuCap();
    const live=Array.from(danmakuLayer.querySelectorAll('.danmaku'));
    for(let i=live.length;i<cap;i++) spawnDanmaku(randomDanmakuText(), true);
  }

  // 后端 AI 生成一句同风格短句（20~30 秒一次）
  async function fetchAiDanmaku(){
    if(aiFetching || !state.danmaku) return;
    aiFetching=true;
    try{
      const res=await fetch('/ai/xiaofei/danmaku',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({text:''})});
      const data=await res.json().catch(()=>({}));
      let c=(data&&data.comment||'').trim();
      if(c.length>20) c=c.slice(0,20);
      if(c){
        // 用 AI 句替换一条旧弹幕，保持条数不变
        const live=Array.from(danmakuLayer.querySelectorAll('.danmaku'));
        if(live.length){
          const el=live[Math.floor(Math.random()*live.length)];
          el.textContent=tt('danmakuLine',{code:xiaofeiNums[Math.floor(Math.random()*xiaofeiNums.length)],text:c});
        }
      }
    }catch(e){/* 失败静默 */ }
    finally{ aiFetching=false; }
  }

  // 启动常驻弹幕墙（进页面即调用）
  async function startDanmaku(){
    if(!state.danmaku) return;              // 设置里关闭则不开
    if(xiaofeiTimer || danmakuStarting) return;   // 已启动/启动中则不再重复
    danmakuStarting=true;
    try{
      await loadDanmakuPool();              // 先取本地短句池
      xiaofeiNums=genXiaofeiNums(24);       // 预生成一批随机编号
      danmakuLayer.classList.add('on');
      topupDanmaku();                       // 预铺一层（负数延迟分散到“已滚到中途”），避免开场空白
      lastDanmakuSpawn=0;
      xiaofeiTimer=setInterval(spawnCycle, 350);   // 轻量检查生成，内部按密度间隔节流，维持流动
      aiTimer=setInterval(fetchAiDanmaku, 25000);  // 每 25 秒取一句 AI 弹幕
    }finally{
      danmakuStarting=false;
    }
  }
  function stopDanmaku(){
    if(xiaofeiTimer){ clearInterval(xiaofeiTimer); xiaofeiTimer=null; }
    if(aiTimer){ clearInterval(aiTimer); aiTimer=null; }
    danmakuLayer.innerHTML='';
    danmakuLayer.classList.remove('on');
  }
  // 密度切换：屏幕上已有的弹幕一律不动，只让“新出现”的弹幕按新密度走。
  // spawnCycle 每次都会实时读 danmakuCap/danmakuSpawnMs（跟随 state.danmakuDensity），
  // 这里只需重置节流时间戳，让下一次新弹幕立即按新间隔生成；不做任何补齐/清空。
  function resumeDanmakuFlow(){
    if(!state.danmaku) return;
    lastDanmakuSpawn=0;   // 让下一条新弹幕按新密度间隔生成
  }

  // ---------- 雏草姬群聊模块 ----------
  const groupUnread=$('groupUnread'), groupSess=$('groupSess');
  const GROUP_POLL_MS = 2000;         // 轮询间隔：仅作为 SSE 不可用时的降级兜底（平时走 SSE 实时推送）
  let groupMsgsArr=[];                // 本地群消息缓存 [{id,senderType,senderLabel,content,createdAt}]
  let groupLastId=0;                  // 已拉取的最新消息 id（SSE/轮询/历史共用，按 id 去重）
  let groupPollTimer=null;            // 降级轮询定时器（SSE 断开时才启动）
  let groupEvtSrc=null;               // SSE 实时推送连接（EventSource）
  let groupUnreadCount=0;             // 未读条数
  let groupSending=false;             // 发送中
  const groupMyIds=new Set();         // 本浏览器发过的群消息 id（用于“你”样式的自识别）

  function groupFmtTime(t){
    const d=new Date(t||Date.now());
    return String(d.getHours()).padStart(2,'0')+':'+String(d.getMinutes()).padStart(2,'0');
  }
  // 渲染到主消息区 #msgsInner
  function groupRender(){
    msgsInner.innerHTML='';
    if(!groupMsgsArr.length){
      msgsInner.innerHTML='<div class="empty"><div class="big gif-big"></div><h2 class="serif">'+esc(tt('groupName'))+'</h2><div class="sub">'+esc(tt('groupEmptySub'))+'</div></div>';
    } else {
      for(const m of groupMsgsArr){
        const isTaffy = m.senderType==='TAFFY';
        const isSuperXf = m.senderType==='SUPER_XIAOFEI';
        const isSelfUser = groupMyIds.has(m.id);
        const av=document.createElement('div'); av.className='g-av'; av.textContent=(isTaffy?'':(isSuperXf?tt('avFei'):(isSelfUser?tt('avYou'):tt('avChick'))));
        const acc=isSelfUser?tt('you'):(isTaffy?'taffy':(isSuperXf?tt('superName'):(m.senderLabel||tt('guestName'))));
        const who=document.createElement('div'); who.className='g-who';
        who.innerHTML='<span class="nm">'+esc(acc)+'</span><span class="tm">'+groupFmtTime(m.createdAt)+'</span>';
        const bubble=document.createElement('div'); bubble.className='g-bubble'; bubble.textContent=m.content;
        const body=document.createElement('div'); body.className='g-body';
        body.appendChild(who); body.appendChild(bubble);
        const row=document.createElement('div'); row.className='group-msg '+(isTaffy?'taffy':(isSuperXf?'super':(isSelfUser?'user':'')));
        row.appendChild(av); row.appendChild(body);
        msgsInner.appendChild(row);
      }
    }
    topTitle.textContent=tt('groupName');
    topSub.textContent=tt('groupSub');
    if(topAv) topAv.classList.remove('hidden');
    if(state.autoscroll) msgs.scrollTop=msgs.scrollHeight;
  }
  function groupRenderUnread(){
    if(groupUnreadCount>0){ groupUnread.textContent=groupUnreadCount>99?'99+':String(groupUnreadCount); groupUnread.classList.remove('hidden'); }
    else groupUnread.classList.add('hidden');
  }
  // 拉取历史（进入群视图时）：与已有缓存合并去重，避免与 SSE 增量消息竞态互盖
  async function groupLoadHistory(){
    try{
      const res=await fetch('/api/group/history?limit=50');
      const list=await res.json().catch(()=>[]);
      groupMergeIncoming(list);
      if(state.view==='group') groupRender();
    }catch(e){ /* 静默 */ }
  }
  // 合并新消息（SSE 推送 / 轮询 / 历史快照共用）：按 id 去重 + 升序，避免重复与乱序；
  // 返回实际新增条数。
  function groupMergeIncoming(list){
    if(!list || !list.length) return 0;
    let added=0;
    for(const m of list){
      if(m && m.id!=null && m.id>groupLastId){ groupMsgsArr.push(m); groupLastId=m.id; added++; }
    }
    if(added>0) groupMsgsArr.sort((a,b)=>a.id-b.id);
    return added;
  }
  // 新消息到达后的统一处理：群视图内直接渲染，否则累计未读角标
  function groupOnNewMessages(added){
    if(added<=0) return;
    if(state.view==='group') groupRender();
    else { groupUnreadCount+=added; groupRenderUnread(); }
  }
  // 增量轮询（降级兜底：仅在 SSE 不可用/断线期间运行）
  let groupPollBusy=false;            // 防重入：上一个请求未返回时跳过本轮，避免并发错序
  async function groupPoll(){
    if(groupPollBusy) return;
    groupPollBusy=true;
    try{
      const res=await fetch('/api/group/poll?afterId='+encodeURIComponent(groupLastId)+'&limit=100');
      const list=await res.json().catch(()=>[]);
      groupOnNewMessages(groupMergeIncoming(list));
    }catch(e){ /* 静默 */ }
    finally{ groupPollBusy=false; }
  }
  // SSE 实时推送：服务端新群消息落库后即刻下发；断线时降级为轮询，重连成功后停掉轮询。
  function groupStartRealtime(){
    groupLoadHistory();                    // 启动即拉取全群历史，供「小菲弹幕」读取所有雏草姬记录
    if(typeof EventSource==='undefined'){
      groupStartFallbackPolling();
      return;
    }
    try{
      groupEvtSrc=new EventSource('/api/group/events?afterId='+encodeURIComponent(groupLastId));
      groupEvtSrc.addEventListener('message', e=>{
        try{
          groupOnNewMessages(groupMergeIncoming([JSON.parse(e.data)]));
        }catch(err){ /* 忽略解析失败的心跳/脏数据 */ }
      });
      groupEvtSrc.onopen=()=>{
        // （重）连成功：停掉降级轮询，实时推送接管；顺带补一次增量防漏（按 id 去重）
        if(groupPollTimer){ clearInterval(groupPollTimer); groupPollTimer=null; }
        groupPoll();
      };
      groupEvtSrc.onerror=()=>{
        // 断线/建连失败：启动降级轮询兜底（EventSource 自身会自动重连，连上后 onopen 会停掉轮询）
        groupStartFallbackPolling();
      };
    }catch(e){
      groupStartFallbackPolling();
    }
  }
  function groupStartFallbackPolling(){
    if(groupPollTimer) return;
    groupPollTimer=setInterval(groupPoll, GROUP_POLL_MS);
  }
  // 进入群视图
  async function selectGroup(){
    state.view='group';
    groupUnreadCount=0; groupRenderUnread();
    renderSidebar();
    await groupLoadHistory();
    groupRender();
    // 游客只可围观、不可发言
    if(state.user){
      input.placeholder=tt('phGroup');
      input.disabled=false;
      sendBtn.disabled=false;
    } else {
      input.placeholder=tt('phGroupGuest');
      input.disabled=true;
      sendBtn.disabled=true;
    }
    setTimeout(()=>{ if(state.user) input.focus(); }, 40);
  }
  // 群内发送（共用主区输入框/发送按钮）
  async function sendGroupMsg(){
    if(groupSending || state.busy) return;
    if(!state.user){ toast(tt('phGroupGuest')); return; }
    let q=(input.value||'').trim();
    if(!q) return;
    q=sanitizeInput(q);
    if(!q) return;
    groupSending=true; setBusy(true); input.value='';
    try{
      const u=state.user ? '&userId='+encodeURIComponent(state.user.code) : '';
      const res=await fetch('/api/group/send?content='+encodeURIComponent(q)+u,{method:'POST'});
      const data=await res.json().catch(()=>({}));
      if(!res.ok){ toast(data.message||tt('sendFailHttp',{status:res.status})); return; }
      if(data && data.message && data.message.id) groupMyIds.add(data.message.id);
      // 自己的发言与塔菲的即时回应都由 SSE 推送过来；补一次增量拉取作兜底（按 id 去重，不会重复）
      groupPoll();
    }catch(e){
      toast(tt('sendFailBackend'));
    }finally{
      groupSending=false; setBusy(false);
      input.focus();
    }
  }
  groupSess.addEventListener('click',()=>selectGroup());

  // ---------- 塔菲主动发言（60s 无输入 → 20% 概率） ----------
  const IDLE_MS = 60 * 1000;      // 无输入窗口长度：60 秒
  const IDLE_CHANCE = 0.2;        // 尝试触发概率：20%
  let lastActive = Date.now();    // 最近一次「用户有输入」的时刻

  // 用户有输入（输入框打字 / 发送）时更新活跃时间
  function touchActive(){ lastActive = Date.now(); }
  function idleTimerTick(){
    // 仅登录用户、空闲超时、且当前不在生成与群视图时，才尝试主动发言（群内冒泡由后端调度）
    if(!state.user) return;
    if(state.view==='group') return;
    if(Date.now() - lastActive < IDLE_MS) return;
    if(state.busy) return;
    if(Math.random() >= IDLE_CHANCE) return;      // 80% 概率继续安静等待
    tryProactive();
  }
  // 请求后端根据上文生成一条主动消息，并追加到当前会话
  async function tryProactive(){
    const s=current(); if(!s) return;
    const cid=(s.id||'default');
    const u=state.user ? '&userId='+encodeURIComponent(state.user.code) : '';
    try{
      const res=await fetch('/ai/proactive?conversationId='+encodeURIComponent(cid)+u,{method:'POST'});
      const data=await res.json();
      if(!res.ok){ if(res.status!==409) toast(data.message||tt('proactiveFail')); return; }
      if(!data || !data.message) return;
      appendMsg('assistant', data.message, tokenize(data.message));
      touchActive();               // 塔菲说完后视为本轮互动结束，重新计空闲
      toast(tt('proactiveToast'));
    }catch(e){ /* 网络失败就安静跳过 */ }
  }

  // ---------- 中英双语切换 ----------
  // 语言按钮文案：当前中文时显示 EN（点了切英文），反之显示 中
  function renderLangBtn(){ const b=$('langToggleBtn'); if(b) b.textContent = TaffyI18n.lang()==='zh' ? 'EN' : '中'; }
  // 切换后刷新所有动态文案：静态 data-i18n、标题、输入框占位、侧栏、群视图、状态栏
  function refreshLang(){
    TaffyI18n.apply(document);
    document.title=tt('doc.mainTitle');
    renderLangBtn(); renderUser();
    const s=current();
    if(state.view==='group'){ input.placeholder=state.user?tt('phGroup'):tt('phGroupGuest'); }
    else if(s){ input.placeholder=s.mode==='super'?tt('phSuper'):tt('phTaffy'); }
    if(s) updateTitle(s); else { topTitle.textContent=tt('newChatTitle'); topSub.textContent=tt('topSubDefault'); }
    renderSidebar();
    if(state.view==='group') groupRender();
    if(!state.busy) statusText.textContent=tt('statusReady');
  }
  if($('langToggleBtn')) $('langToggleBtn').addEventListener('click',()=>{ TaffyI18n.toggle(); refreshLang(); });

  // ---------- init ----------
  TaffyI18n.apply(document);               // 应用首屏静态文案（按已保存/探测到的语言）
  document.title=tt('doc.mainTitle');
  renderLangBtn();
  applyTheme(TT.load());                   // 首屏即应用主题（多预设 / 自定义，与登录页一致）
  renderThemePick();
  const isLogged = !!restoreUser();        // 恢复登录态（持久化）
  renderUser();
  if(isLogged) syncOnline();               // 登录态下向后端同步「在线」
  loadDanmakuPrefs(); syncDanmakuControls();   // 恢复小菲弹幕偏好（开关/位置/大小）
  startInit(isLogged);                     // 未登录 → taffy 先发「提醒登录」问候；已登录 → 正常问候
  groupStartRealtime();                    // 群消息实时推送（SSE 主、轮询降级）：在群视图时渲染，离开时累计未读角标

  // 绑定活跃跟踪：输入框按键 / 输入 / 发送都会重置空闲计时
  input.addEventListener('keydown', touchActive);
  input.addEventListener('input', touchActive);
  sendBtn.addEventListener('click', touchActive);
  // 每 60s 检查一次空闲主动发言
  setInterval(idleTimerTick, IDLE_MS);
})();
