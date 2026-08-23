(function(){
  const $=id=>document.getElementById(id);
  const tt=(k,p)=>TaffyI18n.t(k,p);   // i18n 快捷（避免与 toast 内局部变量 t 冲突）

  // ---------- 主题：与聊天主页共用同一套（预设 × 明暗，见 js/theme.js） ----------
  const TT=TaffyTheme;
  function renderThemeIcon(){
    const sun='<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/>';
    const moon='<path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/>';
    $('themeIcon').innerHTML = TT.currentMode()==='light' ? sun : moon;
  }
  // 应用当前主题；登录页主题按钮在明/暗模式间切换（选中预设不变）
  TT.apply(TT.load());
  renderThemeIcon();
  $('themeBtn').addEventListener('click',()=>{
    TT.toggleMode();
    renderThemeIcon();
  });

  // ---------- 中英双语切换 ----------
  // 语言按钮文案：当前中文时显示 EN（点了切英文），反之显示 中
  function renderLangBtn(){ const b=$('langBtn'); if(b) b.textContent = TaffyI18n.lang()==='zh' ? 'EN' : '中'; }

  // ---------- 模式切换 ----------
  const loginForm=$('loginForm'), registerForm=$('registerForm');
  let curMode='login';   // 当前登录/注册模式（语言切换后需重刷标题）
  function setAuthMode(mode){
    curMode=mode;
    const isRegister = mode==='register';
    $('authTitle').textContent = isRegister ? tt('registerTitleAuth') : tt('loginTitleAuth');
    loginForm.classList.toggle('hidden', isRegister);
    registerForm.classList.toggle('hidden', !isRegister);
    $('authModeSeg').querySelectorAll('button').forEach(b=>b.classList.toggle('active', b.dataset.v===mode));
  }
  $('authModeSeg').addEventListener('click',e=>{const b=e.target.closest('button'); if(b) setAuthMode(b.dataset.v)});
  $('toRegister').addEventListener('click',e=>{e.preventDefault(); setAuthMode('register')});
  $('toLogin').addEventListener('click',e=>{e.preventDefault(); setAuthMode('login')});
  $('gotoGuest').addEventListener('click',e=>{e.preventDefault(); enterChat(null);});

  // ---------- toast ----------
  let toastTimer;
  function toast(msg){
    let t=document.querySelector('.toast');
    if(!t){ t=document.createElement('div'); t.className='toast'; document.body.appendChild(t); }
    t.textContent=msg; t.style.opacity=1;
    clearTimeout(toastTimer);
    toastTimer=setTimeout(()=>t.style.opacity=0,1600);
  }

  // 登录成功/注册成功/游客进入后，写 localStorage 并跳到主界面。
  // 用户态键与 app.js 共用（taffy_user_v1）；游客不写值，app.js 读不到即视为未登录。
  const USER_KEY='taffy_user_v1';
  const TOKEN_KEY='taffy_token_v1';
  function saveToken(t){ try{ if(t) localStorage.setItem(TOKEN_KEY,t); else localStorage.removeItem(TOKEN_KEY); }catch(e){} }
  function enterChat(user){
    if(user) localStorage.setItem(USER_KEY, JSON.stringify(user));
    else saveToken('');   // 游客进入：清除可能残留的 token
    location.href='index.html';
  }

  // 登录
  loginForm.addEventListener('submit', async e=>{
    e.preventDefault();
    const identifier=$('loginId').value.trim(), pass=$('loginPass').value;
    if(!identifier||!pass){ toast(tt('loginNeed')); return; }
    try{
      const res=await fetch('/api/users/login',{method:'POST',headers:{'Content-Type':'application/json'},
        body:JSON.stringify({identifier,password:pass})});
      const data=await res.json();
      if(!res.ok){ toast(data.message||tt('loginFail')); return; }
      saveToken(data.token);   // V6：保存 JWT，后续请求经 Authorization 自动携带
      toast(tt('welcomeBack',{name: data.user.nickname||tt('userCode',{code:data.user.code})}));
      setTimeout(()=>enterChat(data.user), 600);
    }catch(err){ toast(tt('loginFailErr')+err.message); }
  });

  // 注册（昵称 + 密码）→ 系统分配识别码 → 告诉用户并自动登录
  registerForm.addEventListener('submit', async e=>{
    e.preventDefault();
    const nickname=$('regNickname').value.trim(), pass=$('regPass').value;
    if(!nickname){ toast(tt('nickRequired')); return; }
    if(pass.length<6){ toast(tt('passMin6')); return; }
    try{
      const res=await fetch('/api/users/register',{method:'POST',headers:{'Content-Type':'application/json'},
        body:JSON.stringify({password:pass,nickname})});
      const data=await res.json();
      if(!res.ok){ toast(data.message||tt('regFail')); return; }
      const u=data.user;
      saveToken(data.token);   // V6：注册成功直接签发 JWT
      toast(tt('regOk',{code:u.code}));
      setTimeout(()=>enterChat(u), 900);
    }catch(err){ toast(tt('regFailErr')+err.message); }
  });

  // 语言切换：刷新静态文案、页面标题与登录/注册标题，按钮文案同步翻转
  $('langBtn').addEventListener('click',()=>{
    TaffyI18n.toggle();
    TaffyI18n.apply(document);
    document.title=tt('doc.loginTitle');
    renderLangBtn();
    setAuthMode(curMode);
  });

  // 首屏：应用静态文案（按已保存/探测到的语言）与默认登录模式
  TaffyI18n.apply(document);
  document.title=tt('doc.loginTitle');
  renderLangBtn();
  setAuthMode('login');
  $('loginId').focus();
})();
