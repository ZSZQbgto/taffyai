/* ============================================================
   taffy — 中英双语 i18n 引擎
   语言偏好保存在 localStorage（键 taffy_lang_v1），首次访问按浏览器语言自动探测。
   - t(key, params)       取当前语言文案，支持 {name} 占位符插值
   - list(key)            取当前语言的文案数组
   - apply(root)          扫描 data-i18n / data-i18n-ph / data-i18n-title 属性并应用
   - setLang / toggle     切换语言（由页面自行在切换后刷新动态内容）
   另外全局拦截 fetch，为同源请求自动附带 Accept-Language 头，供后端返回对应语言的文案。
   ============================================================ */
window.TaffyI18n = (function(){
  'use strict';
  var KEY='taffy_lang_v1';

  // ---------- 中文文案 ----------
  var zh = {
    // 页面标题
    'doc.mainTitle':'taffy · AI 对话',
    'doc.loginTitle':'登录 / 注册 · taffy',
    // 侧栏
    'newChat':'新建会话',
    'chatWithTaffy':'跟 taffy 聊',
    'chatWithSuper':'跟超级小菲聊',
    'sessLabel':'会话',
    'groupName':'雏草姬群',
    'settings':'偏好设置',
    'userAreaTitle':'登录 / 注册',
    'guestName':'雏草姬',
    'guestAv':'雏',
    'clickAuth':'点击登录 / 注册',
    'onlineTitle':'在线状态',
    'logout':'退出登录',
    // 顶栏
    'themeToggleTitle':'切换明暗主题',
    'langToggleTitle':'切换中英语言',
    'newChatTitle':'新对话',
    'topSubDefault':'taffy · 流式对话',
    'statusReady':'就绪喵~',
    'statusGenerating':'生成中喵~…',
    'statusNotLogged':'未登录喵~',
    'exportTitle':'导出对话',
    // 输入区
    'phTaffy':'跟 taffy 说点什么喵~…（Enter 发送，Shift+Enter 换行）',
    'phSuper':'跟超级小菲说点什么喵~…（Enter 发送，Shift+Enter 换行）',
    'phGroup':'在群里说点什么喵~…（Enter 发送，Shift+Enter 换行）',
    'phGroupGuest':'游客只能围观，登录后才能进群发言喵~',
    'composerHint':'发送 Enter · 换行 Shift+Enter · 会话会自动保存，刷新或重启后仍在喵~',
    // 设置面板
    'settingsTitle':'偏好设置',
    'themeTitle':'主题',
    'themeDesc':'多套预设，或自定义主题色',
    'preset.blue':'默认蓝','preset.midnight':'午夜蓝','preset.forest':'森绿','preset.energy':'活力橙','preset.cream':'奶油',
    'themeMode':'模式','modeLight':'浅色','modeDark':'深色',
    'customTheme':'✎ 自定义主题','accentColor':'强调色','bgColor':'底色','depthLabel':'深/浅','depthDark':'深','depthLight':'浅','applyCustom':'应用自定义',
    'fontSizeTitle':'字体大小','fontSizeDesc':'调整对话文本大小','sizeCompact':'紧凑','sizeDefault':'适中','sizeComfortable':'舒适',
    'codeHlTitle':'代码高亮','codeHlDesc':'自动将回复中的代码块着色',
    'autoscrollTitle':'自动滚动','autoscrollDesc':'流式输出时跟随最新内容',
    'danmakuTitle':'小菲弹幕','danmakuDesc':'进页面起就常驻播放的一层小菲弹幕：屏幕上同时保持着 5~20 条「小菲XXXX：句子」，内容来自 taffy 短句池并会周期刷新',
    'densityTitle':'弹幕密度','densityDesc':'屏幕上同时保留的弹幕条数：稀疏约 5 条、适中 11~15 条、密集 18~20 条',
    'densityLow':'稀疏','densityNormal':'适中','densityHigh':'密集',
    'memoryTitle':'对话记忆','memoryDesc':'taffy 记得同一个会话里的跨消息上下文，不同会话的记忆彼此分开','memoryClear':'清空记忆',
    'clearAll':'清空所有会话',
    // 个人信息面板
    'profileTitle':'个人信息',
    'f.realName':'姓名','f.gender':'性别','f.genderPh':'男 / 女 / 其他','f.birthday':'生日','f.birthdayPh':'如 2000-01-01',
    'f.phone':'手机号','f.email':'邮箱','f.city':'城市','f.occupation':'职业','f.constellation':'星座','f.bloodType':'血型',
    'f.hobbies':'爱好','f.hobbiesPh':'逗号分隔','f.motto':'座右铭','f.selfIntro':'自我介绍',
    'profileSave':'保存资料',
    'profileHint':'昵称与识别码不能在这里改喵~；资料保存后 taffy 会更懂你哦。',
    // 通用确认框
    'confirmTitle':'确认','closeTitle':'关闭','cancel':'取消','ok':'确定','dangerOk':'删除','confirmDefault':'确定要继续吗喵~？','clearOk':'清空',
    // 登录 / 注册页
    'loginBrandSub':'雏草姬 · 登录 / 注册',
    'loginTitleAuth':'雏草姬登录','registerTitleAuth':'雏草姬注册',
    'segLogin':'登录','segRegister':'注册',
    'loginIdLabel':'昵称 / 识别码','loginIdPh':'输入昵称或识别码喵~，如 taffy 或 18',
    'loginPassLabel':'密码','loginPassPh':'输入密码','loginBtn':'登 录',
    'noAccount':'还没有账号？','toRegister':'去注册',
    'regNicknameLabel':'昵称 *','regNicknamePh':'你想让 taffy 怎么称呼你',
    'regPassLabel':'密码 *','regPassPh':'至少 6 位','registerBtn':'注册',
    'regHint':'注册成功后 taffy 会给你分配一个识别码并自动登录喵~。记得收好识别码和密码，之后用昵称或识别码就能回来找 taffy 啦。',
    'hasAccount':'已有账号？','toLogin':'去登录',
    'skipLogin':'先逛逛，暂不登录 →',
    'loginFoot':'taffy · 雏草姬的流式对话助手',
    // app.js 动态文案
    'notLoggedIn':'未登录',
    'notLogged':'未登录喵~',
    'editProfileMail':' · 点击编辑资料',
    'clickAuthMail':'点击登录 / 注册',
    'online':'在线','offline':'离线',
    'logoutToast':'已退出登录，taffy 送你回去当游客喵~',
    'guestNotice':'喵~你现在是**游客**在和小菲聊天哦。想让我记住你、陪你更久，就先去[登录](login.html)吧喵~',
    'profileFillFirst':'先填一些个人信息再保存嘛喵~',
    'profileSaveFail':'保存失败喵~',
    'profileSaved':'资料已保存喵~',
    'profileSaveErr':'保存失败喵~：',
    'superName':'超级小菲',
    'taffySub':'taffy 流式对话',
    'newSessionFail':'新建会话失败喵~：',
    'loadMsgFail':'加载消息失败喵~：',
    'delConfirm':'确定要把会话「{title}」删掉吗喵~？删掉后就再也找不回来了哦。',
    'delConfirmAny':'确定要删掉这个会话吗喵~？',
    'delConfirmTitle':'删除会话',
    'delFail':'删除失败喵~：',
    'msgsCount':'{n} 条消息 · {who}',
    'greetThinking':'努力想想喵~',
    'errGreet':[
      '喵~呜…taffy 走丢了，等会儿再找我喵~','喵~呜…taffy 那边开小差了，刷新一下好不好',
      '喵~…网络好像走神了，taffy 没能赶到喵~','喵~呜…小菲今天没连上线，稍后再来陪我玩喵~',
      '喵~…taffy 说话卡住了，等下凉快一点再问我喵~','喵~呜…信号被猫猫叼走了，先缓缓再找我喵~',
      '喵~…taffy 一时想不知道聊什么了，晚点再来喵~','喵~呜…连接不小心睡着啦，戳一下刷新看看喵~',
      '喵~…taffy 的巧思被风吹走了，过一会儿再聊喵~','喵~呜…现在taffy不在状态，等你回来我们再聊喵~'
    ],
    'you':'你','copy':'复制','copied':'已复制喵~',
    'relayPending':'带话处理中喵~…',
    'relayFailHttp':'转发失败喵~ (HTTP {status})',
    'relayDone':'已把「{message}」带给 {to} 号喵~\n\n{relayed}',
    'relayDoneShort':'带话完成喵~',
    'relayBackendDown':'带话失败，请确认后端已启动喵~',
    'relayConfirmAsk':'塔菲听出你要给「{to} 号」带句话喵~：\n“{message}”\n\n回一句 **确认**（或“发送”）taffy 就替你发出去；回“取消”就不发喵~',
    'relayCancelOk':'好喵~，那 ta 就不发了，你还有什么想聊的喵~',
    'emptyResponse':'（taffy 没说出话来喵~…）',
    'httpFail':'请求失败喵~ (HTTP {status})',
    'retryToast':'网络似乎断了，taffy 试着重新连（{n}/{max}）…',
    'connFailFinal':'喵~呜…连不上后端了，请检查网络或确认后端已启动（/ai/chat/stream）',
    'noCodeBlock':'没找到代码块喵~','codeCopied':'代码已复制喵~','copyFail':'复制失败喵~',
    'exportNone':'没有可导出的内容喵~','exportDone':'已导出 {file} 喵~',
    'fontSizeSet':'字号已设为{v}喵~',
    'danmakuOn':'小菲弹幕已开启喵~','danmakuOff':'小菲弹幕已关闭喵~',
    'danmakuLine':'小菲{code}：{text}',
    'densityToast':'弹幕密度：{v}喵~',
    'noActiveSess':'没有活动会话喵~','memCleared':'对话记忆已清空喵~','memClearFail':'清空失败喵~：',
    'noSessClear':'没有可清空的会话喵~',
    'clearAllConfirm':'确定要清空所有会话吗喵~？全部会话和消息都会被删掉，找不回来了哦。',
    'clearAllTitle':'清空所有会话','allCleared':'已清空所有会话喵~',
    'themeChanged':'主题已换成「{name}」喵~','modeLightOn':'已切到浅色模式喵~','modeDarkOn':'已切到深色模式喵~',
    'modeLightShort':'已切到浅色喵~','modeDarkShort':'已切到深色喵~',
    'groupSub':'所有人共享一个群 · taffy 随机冒泡',
    'groupEmptySub':'所有人共享一个群 · taffy 随机冒泡，人少逐一回、消息密时挑着回',
    'avYou':'你','avChick':'雏','avFei':'菲',
    'sendFailHttp':'发送失败喵~ (HTTP {status})','sendFailBackend':'发送失败，请确认后端已启动喵~',
    'proactiveFail':'主动消息生成失败喵~','proactiveToast':'塔菲看你没说话，先开口喵~',
    // login.js 动态文案
    'loginNeed':'请输入昵称/识别码和密码喵~',
    'loginFail':'登录失败喵~','welcomeBack':'欢迎回来，{name} 喵~','loginFailErr':'登录失败喵~：',
    'nickRequired':'昵称必填喵~','passMin6':'密码至少 6 位喵~',
    'regFail':'注册失败喵~','regOk':'注册成功！你的识别码是 {code}，已自动登录喵~','regFailErr':'注册失败喵~：',
    'userCode':'识别码 {code}'
  };

  // ---------- 英文文案 ----------
  var en = {
    'doc.mainTitle':'taffy · AI Chat',
    'doc.loginTitle':'Login / Register · taffy',
    'newChat':'New Chat',
    'chatWithTaffy':'Chat with taffy',
    'chatWithSuper':'Chat with Super Xiaofei',
    'sessLabel':'Chats',
    'groupName':'Chicks Group',
    'settings':'Preferences',
    'userAreaTitle':'Login / Register',
    'guestName':'Chick',
    'guestAv':'C',
    'clickAuth':'Click to login / register',
    'onlineTitle':'Online status',
    'logout':'Log out',
    'themeToggleTitle':'Toggle light/dark theme',
    'langToggleTitle':'Switch language',
    'newChatTitle':'New Chat',
    'topSubDefault':'taffy · Streaming Chat',
    'statusReady':'Ready',
    'statusGenerating':'Generating…',
    'statusNotLogged':'Not logged in',
    'exportTitle':'Export conversation',
    'phTaffy':'Say something to taffy… (Enter to send, Shift+Enter for new line)',
    'phSuper':'Say something to Super Xiaofei… (Enter to send, Shift+Enter for new line)',
    'phGroup':'Say something in the group… (Enter to send, Shift+Enter for new line)',
    'phGroupGuest':'Guests can only watch. Log in to speak in the group',
    'composerHint':'Enter to send · Shift+Enter for new line · Chats are saved automatically and survive refresh or restart',
    'settingsTitle':'Preferences',
    'themeTitle':'Theme',
    'themeDesc':'Several presets, or a custom theme color',
    'preset.blue':'Default Blue','preset.midnight':'Midnight Blue','preset.forest':'Forest Green','preset.energy':'Energy Orange','preset.cream':'Cream',
    'themeMode':'Mode','modeLight':'Light','modeDark':'Dark',
    'customTheme':'✎ Custom Theme','accentColor':'Accent','bgColor':'Background','depthLabel':'Dark/Light','depthDark':'Dark','depthLight':'Light','applyCustom':'Apply Custom',
    'fontSizeTitle':'Font Size','fontSizeDesc':'Adjust chat text size','sizeCompact':'Compact','sizeDefault':'Default','sizeComfortable':'Comfortable',
    'codeHlTitle':'Code Highlight','codeHlDesc':'Automatically colorize code blocks in replies',
    'autoscrollTitle':'Auto Scroll','autoscrollDesc':'Follow the latest content while streaming',
    'danmakuTitle':'Xiaofei Danmaku','danmakuDesc':'A persistent danmaku layer of Xiaofei comments: 5~20 "XiaofeiXXXX: sentence" items on screen at once, drawn from taffy\'s short-line pool and refreshed periodically',
    'densityTitle':'Danmaku Density','densityDesc':'Danmaku items kept on screen at once: sparse ~5, normal 11~15, dense 18~20',
    'densityLow':'Sparse','densityNormal':'Normal','densityHigh':'Dense',
    'memoryTitle':'Chat Memory','memoryDesc':'taffy remembers context across messages within the same chat; memories of different chats are kept apart','memoryClear':'Clear Memory',
    'clearAll':'Clear All Chats',
    'profileTitle':'Profile',
    'f.realName':'Name','f.gender':'Gender','f.genderPh':'Male / Female / Other','f.birthday':'Birthday','f.birthdayPh':'e.g. 2000-01-01',
    'f.phone':'Phone','f.email':'Email','f.city':'City','f.occupation':'Occupation','f.constellation':'Zodiac','f.bloodType':'Blood Type',
    'f.hobbies':'Hobbies','f.hobbiesPh':'Comma separated','f.motto':'Motto','f.selfIntro':'Self-introduction',
    'profileSave':'Save Profile',
    'profileHint':'Nickname and code cannot be changed here; after saving your profile, taffy will understand you better.',
    'confirmTitle':'Confirm','closeTitle':'Close','cancel':'Cancel','ok':'OK','dangerOk':'Delete','confirmDefault':'Are you sure you want to continue?','clearOk':'Clear',
    'loginBrandSub':'Chicks · Login / Register',
    'loginTitleAuth':'Chick Login','registerTitleAuth':'Chick Register',
    'segLogin':'Login','segRegister':'Register',
    'loginIdLabel':'Nickname / Code','loginIdPh':'Enter your nickname or code, e.g. taffy or 18',
    'loginPassLabel':'Password','loginPassPh':'Enter password','loginBtn':'Login',
    'noAccount':'No account yet?','toRegister':'Register',
    'regNicknameLabel':'Nickname *','regNicknamePh':'What should taffy call you',
    'regPassLabel':'Password *','regPassPh':'At least 6 characters','registerBtn':'Register',
    'regHint':'After registering, taffy assigns you a code and logs you in automatically. Keep your code and password safe — you can come back with either your nickname or code.',
    'hasAccount':'Already have an account?','toLogin':'Login',
    'skipLogin':'Just look around, skip login →',
    'loginFoot':'taffy · Streaming chat assistant for chicks',
    'notLoggedIn':'Not logged in',
    'notLogged':'Not logged in',
    'editProfileMail':' · Click to edit profile',
    'clickAuthMail':'Click to login / register',
    'online':'Online','offline':'Offline',
    'logoutToast':'Logged out. taffy sends you back as a guest~',
    'guestNotice':'Meow~ You are chatting with Xiaofei as a **guest**. If you want me to remember you and stay longer, [log in](login.html) first~',
    'profileFillFirst':'Fill in some profile fields before saving~',
    'profileSaveFail':'Failed to save',
    'profileSaved':'Profile saved~',
    'profileSaveErr':'Failed to save: ',
    'superName':'Super Xiaofei',
    'taffySub':'taffy streaming chat',
    'newSessionFail':'Failed to create chat: ',
    'loadMsgFail':'Failed to load messages: ',
    'delConfirm':'Delete chat "{title}"? It can never be recovered once deleted.',
    'delConfirmAny':'Delete this chat?',
    'delConfirmTitle':'Delete Chat',
    'delFail':'Failed to delete: ',
    'msgsCount':'{n} messages · {who}',
    'greetThinking':'Let me think…',
    'errGreet':[
      'Meow~ taffy got lost, come back in a bit','Meow~ taffy drifted off, how about a refresh',
      'Meow~ the network zoned out, taffy couldn\'t make it','Meow~ Xiaofei isn\'t online today, come play later',
      'Meow~ taffy\'s words got stuck, ask me again in a moment','Meow~ a cat carried the signal away, take a breather first',
      'Meow~ taffy can\'t think of a topic right now, come back later','Meow~ the connection fell asleep, tap refresh and see',
      'Meow~ taffy\'s ideas were blown away, let\'s chat in a while','Meow~ taffy isn\'t in the zone right now, we\'ll chat when you\'re back'
    ],
    'you':'You','copy':'Copy','copied':'Copied',
    'relayPending':'Relaying your message…',
    'relayFailHttp':'Relay failed (HTTP {status})',
    'relayDone':'Delivered "{message}" to Chick #{to}\n\n{relayed}',
    'relayDoneShort':'Message relayed',
    'relayBackendDown':'Relay failed. Please make sure the backend is running',
    'relayConfirmAsk':'taffy heard you want to relay a message to Chick #{to}:\n"{message}"\n\nReply **confirm** (or "send") and taffy will deliver it; reply "cancel" to skip',
    'relayCancelOk':'Okay, then it won\'t be sent. Anything else you want to chat about?',
    'emptyResponse':'(taffy couldn\'t say anything…)',
    'httpFail':'Request failed (HTTP {status})',
    'retryToast':'Network seems down, taffy is reconnecting ({n}/{max})…',
    'connFailFinal':'Meow~ cannot reach the backend. Check your network or make sure the backend is running (/ai/chat/stream)',
    'noCodeBlock':'No code block found','codeCopied':'Code copied','copyFail':'Copy failed',
    'exportNone':'Nothing to export','exportDone':'Exported {file}',
    'fontSizeSet':'Font size set to {v}',
    'danmakuOn':'Xiaofei danmaku turned on','danmakuOff':'Xiaofei danmaku turned off',
    'danmakuLine':'Xiaofei{code}: {text}',
    'densityToast':'Danmaku density: {v}',
    'noActiveSess':'No active chat','memCleared':'Chat memory cleared','memClearFail':'Failed to clear: ',
    'noSessClear':'No chats to clear',
    'clearAllConfirm':'Clear all chats? Every chat and message will be deleted and can never be recovered.',
    'clearAllTitle':'Clear All Chats','allCleared':'All chats cleared',
    'themeChanged':'Theme changed to "{name}"','modeLightOn':'Switched to light mode','modeDarkOn':'Switched to dark mode',
    'modeLightShort':'Switched to light','modeDarkShort':'Switched to dark',
    'groupSub':'Everyone shares one group · taffy pops up randomly',
    'groupEmptySub':'Everyone shares one group · taffy pops up randomly; replies one by one when quiet, picks and replies when busy',
    'avYou':'Y','avChick':'C','avFei':'X',
    'sendFailHttp':'Send failed (HTTP {status})','sendFailBackend':'Send failed. Please make sure the backend is running',
    'proactiveFail':'Failed to generate a proactive message','proactiveToast':'taffy noticed you were quiet and spoke up first~',
    'loginNeed':'Please enter your nickname/code and password',
    'loginFail':'Login failed','welcomeBack':'Welcome back, {name}~','loginFailErr':'Login failed: ',
    'nickRequired':'Nickname is required','passMin6':'Password must be at least 6 characters',
    'regFail':'Registration failed','regOk':'Registered! Your code is {code}. Logged in automatically~','regFailErr':'Registration failed: ',
    'userCode':'Code {code}'
  };

  var DICTS={ zh:zh, en:en };

  // ---------- 语言探测与持久化 ----------
  function stored(){ try{ return localStorage.getItem(KEY); }catch(e){ return null; } }
  function detect(){
    var s=stored();
    if(s==='zh' || s==='en') return s;
    var nav=(navigator.language||'zh-CN').toLowerCase();
    return nav.indexOf('zh')===0 ? 'zh' : 'en';
  }
  var lang=detect();

  function dict(){ return DICTS[lang]||DICTS.zh; }
  /** 取文案；缺失时回退中文，再回退 key 本身。支持 {name} 插值。 */
  function t(key, params){
    var s=dict()[key];
    if(s==null) s=DICTS.zh[key];
    if(s==null) return key;
    if(params){ for(var k in params){ s=s.split('{'+k+'}').join(String(params[k])); } }
    return s;
  }
  /** 取文案数组（如出错问候池）。 */
  function list(key){
    var v=dict()[key];
    if(v==null || !v.length) v=DICTS.zh[key]||[];
    return v;
  }
  /** 把 data-i18n / data-i18n-ph / data-i18n-title 应用到 DOM。 */
  function apply(root){
    root=root||document;
    root.querySelectorAll('[data-i18n]').forEach(function(el){ el.textContent=t(el.getAttribute('data-i18n')); });
    root.querySelectorAll('[data-i18n-ph]').forEach(function(el){ el.setAttribute('placeholder', t(el.getAttribute('data-i18n-ph'))); });
    root.querySelectorAll('[data-i18n-title]').forEach(function(el){ el.setAttribute('title', t(el.getAttribute('data-i18n-title'))); });
  }
  function setLang(l){
    if(l!=='zh' && l!=='en') return;
    lang=l;
    try{ localStorage.setItem(KEY, l); }catch(e){}
    document.documentElement.setAttribute('lang', l==='zh' ? 'zh-CN' : 'en');
  }
  function toggle(){ setLang(lang==='zh' ? 'en' : 'zh'); return lang; }

  // 初始化：<html> 上标记当前语言
  document.documentElement.setAttribute('lang', lang==='zh' ? 'zh-CN' : 'en');

  // ---------- 全局 fetch 拦截：附带 Accept-Language，供后端返回对应语言 ----------
  (function(){
    var orig=window.fetch.bind(window);
    window.fetch=function(url, opts){
      opts=opts||{}; opts.headers=opts.headers||{};
      if(!opts.headers['Accept-Language']){
        opts.headers['Accept-Language']=(lang==='zh') ? 'zh-CN' : 'en';
      }
      return orig(url, opts);
    };
  })();

  return { KEY:KEY, t:t, list:list, apply:apply, lang:function(){ return lang; }, setLang:setLang, toggle:toggle };
})();
