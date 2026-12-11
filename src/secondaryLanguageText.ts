import type { AppLanguage } from "./language";

type TextPack = Record<string, string>;

export const AUTH_TRANSLATIONS_ASIAN: Partial<Record<AppLanguage, TextPack>> = {
  "zh-CN": {
    language:"简体中文", create:"创建账户", welcome:"欢迎回来", join:"加入 HangOwler，与好友保持联系。",
    introLogin:"登录以继续之前的对话。", continue:"继续使用", google:"Google", orEmail:"或使用邮箱",
    name:"姓名", email:"邮箱地址", emailOrUsername:"邮箱或用户名", password:"密码（至少 8 个字符）",
    wait:"请稍候…", continueEmail:"使用邮箱继续", createAccount:"创建账户", signIn:"登录", back:"返回",
    existing:"已经有账户？", newUser:"初次使用 HangOwler？", verify:"账户已创建！请查看收件箱并验证邮箱，然后登录。",
    verifyRequired:"请使用我们发送的链接验证邮箱，然后重新登录。", invalidEmail:"请输入有效的邮箱地址。",
    forgotPassword:"忘记密码？", resetSent:"如果该邮箱已关联账户，密码重置链接已发送。请检查收件箱和垃圾邮件。",
    resetEmailRequired:"请先输入与你的账户关联的邮箱地址（不是用户名）。",
    resetFailed:"无法发送密码重置邮件。请检查邮箱地址后重试。"
  },
  "zh-TW": {
    language:"繁體中文", create:"建立帳戶", welcome:"歡迎回來", join:"加入 HangOwler，與好友保持聯繫。",
    introLogin:"登入以繼續先前的對話。", continue:"繼續使用", google:"Google", orEmail:"或使用電子郵件",
    name:"姓名", email:"電子郵件地址", emailOrUsername:"電子郵件或使用者名稱", password:"密碼（至少 8 個字元）",
    wait:"請稍候…", continueEmail:"使用電子郵件繼續", createAccount:"建立帳戶", signIn:"登入", back:"返回",
    existing:"已經有帳戶？", newUser:"第一次使用 HangOwler？", verify:"帳戶已建立！請查看收件匣並驗證電子郵件，然後登入。",
    verifyRequired:"請使用我們寄送的連結驗證電子郵件，然後重新登入。", invalidEmail:"請輸入有效的電子郵件地址。",
    forgotPassword:"忘記密碼？", resetSent:"如果此電子郵件已連結帳戶，密碼重設連結已寄出。請檢查收件匣與垃圾郵件。",
    resetEmailRequired:"請先輸入與帳戶連結的電子郵件地址（不是使用者名稱）。",
    resetFailed:"無法寄送密碼重設郵件。請檢查地址後再試一次。"
  },
  ko: {
    language:"한국어", create:"계정 만들기", welcome:"다시 오신 것을 환영합니다", join:"HangOwler에 가입하고 소중한 사람들과 연결하세요.",
    introLogin:"로그인하여 이전 대화를 이어가세요.", continue:"계속하기", google:"Google", orEmail:"또는 이메일 사용",
    name:"이름", email:"이메일 주소", emailOrUsername:"이메일 또는 사용자 이름", password:"비밀번호(8자 이상)",
    wait:"잠시만 기다려 주세요…", continueEmail:"이메일로 계속", createAccount:"계정 만들기", signIn:"로그인", back:"뒤로",
    existing:"이미 계정이 있나요?", newUser:"HangOwler가 처음인가요?", verify:"계정이 생성되었습니다! 받은편지함에서 이메일을 인증한 다음 로그인하세요.",
    verifyRequired:"전송된 링크로 이메일을 인증한 다음 다시 로그인하세요.", invalidEmail:"계속하려면 올바른 이메일 주소를 입력하세요.",
    forgotPassword:"비밀번호를 잊으셨나요?", resetSent:"해당 이메일을 사용하는 계정이 있다면 비밀번호 재설정 링크를 보냈습니다. 받은편지함과 스팸함을 확인하세요.",
    resetEmailRequired:"먼저 계정에 연결된 이메일 주소를 입력하세요(사용자 이름이 아님).",
    resetFailed:"재설정 이메일을 보낼 수 없습니다. 주소를 확인하고 다시 시도하세요."
  },
  ja: {
    language:"日本語", create:"アカウントを作成", welcome:"おかえりなさい", join:"HangOwler に参加して、大切な人たちとつながりましょう。",
    introLogin:"ログインして会話を続けましょう。", continue:"続行", google:"Google", orEmail:"またはメールアドレスを使用",
    name:"名前", email:"メールアドレス", emailOrUsername:"メールアドレスまたはユーザー名", password:"パスワード（8文字以上）",
    wait:"お待ちください…", continueEmail:"メールアドレスで続行", createAccount:"アカウントを作成", signIn:"ログイン", back:"戻る",
    existing:"すでにアカウントをお持ちですか？", newUser:"HangOwler は初めてですか？", verify:"アカウントを作成しました。受信トレイでメールを確認して認証し、ログインしてください。",
    verifyRequired:"送信されたリンクからメールアドレスを認証して、もう一度ログインしてください。", invalidEmail:"有効なメールアドレスを入力してください。",
    forgotPassword:"パスワードをお忘れですか？", resetSent:"このメールアドレスにアカウントがある場合、再設定リンクを送信しました。受信トレイと迷惑メールを確認してください。",
    resetEmailRequired:"先にアカウントに登録したメールアドレスを入力してください（ユーザー名ではありません）。",
    resetFailed:"再設定メールを送信できませんでした。アドレスを確認して再試行してください。"
  }
};

export const AUTH_EXTRA_ASIAN: Partial<Record<AppLanguage, TextPack>> = {
  "zh-CN": { nameLabel:"姓名", emailLabel:"邮箱地址", passwordLabel:"密码", hint8:"至少使用 8 个字符", verifyNote:"我们会发送一封邮件来验证你的邮箱。", nameRequired:"请输入姓名以创建账户。", usernameStep:"只需最后一步即可加入对话", chooseUsername:"选择用户名", usernameIntro:"使用 HangOwler 需要设置用户名。朋友可以通过此公开用户名找到你，你的邮箱将保持私密。", publicUsername:"公开用户名", usernameHelp:"使用 3–24 个字母、数字或下划线。之后可以更改。", usernamePlaceholder:"例如 owl_friend", usernameSaving:"正在保存…", createUsername:"创建用户名", signOut:"退出登录", usernameInvalid:"请选择 3–24 个字母、数字或下划线。", usernameSaveFailed:"无法保存用户名。", showPassword:"显示", hidePassword:"隐藏", or:"或" },
  "zh-TW": { nameLabel:"姓名", emailLabel:"電子郵件地址", passwordLabel:"密碼", hint8:"至少使用 8 個字元", verifyNote:"我們會寄送驗證連結到你的電子郵件。", nameRequired:"請輸入姓名以建立帳戶。", usernameStep:"只差最後一步即可加入對話", chooseUsername:"選擇使用者名稱", usernameIntro:"使用 HangOwler 必須設定使用者名稱。朋友可以透過這個公開名稱找到你，你的電子郵件會保持私密。", publicUsername:"公開使用者名稱", usernameHelp:"使用 3–24 個字母、數字或底線。之後可以更改。", usernamePlaceholder:"例如 owl_friend", usernameSaving:"正在儲存…", createUsername:"建立使用者名稱", signOut:"登出", usernameInvalid:"請選擇 3–24 個字母、數字或底線。", usernameSaveFailed:"無法儲存使用者名稱。", showPassword:"顯示", hidePassword:"隱藏", or:"或" },
  ko: { nameLabel:"이름", emailLabel:"이메일 주소", passwordLabel:"비밀번호", hint8:"8자 이상 사용하세요", verifyNote:"이메일 인증 링크를 보내드립니다.", nameRequired:"계정을 만들려면 이름을 입력하세요.", usernameStep:"대화에 참여하기 위한 마지막 단계", chooseUsername:"사용자 이름 선택", usernameIntro:"HangOwler를 사용하려면 사용자 이름이 필요합니다. 친구들은 이 공개 이름으로 회원님을 찾을 수 있으며 이메일은 비공개로 유지됩니다.", publicUsername:"공개 사용자 이름", usernameHelp:"영문자, 숫자 또는 밑줄 3~24자를 사용하세요. 나중에 변경할 수 있습니다.", usernamePlaceholder:"예: owl_friend", usernameSaving:"저장 중…", createUsername:"사용자 이름 만들기", signOut:"로그아웃", usernameInvalid:"영문자, 숫자 또는 밑줄 3~24자를 선택하세요.", usernameSaveFailed:"사용자 이름을 저장할 수 없습니다.", showPassword:"표시", hidePassword:"숨기기", or:"또는" },
  ja: { nameLabel:"名前", emailLabel:"メールアドレス", passwordLabel:"パスワード", hint8:"8文字以上で入力してください", verifyNote:"メール認証リンクを送信します。", nameRequired:"アカウントを作成するには名前を入力してください。", usernameStep:"会話に参加するための最後のステップ", chooseUsername:"ユーザー名を選択", usernameIntro:"HangOwlerを利用するにはユーザー名が必要です。友達はこの公開ハンドルであなたを見つけられます。メールアドレスは非公開です。", publicUsername:"公開ユーザー名", usernameHelp:"英字、数字、アンダースコアを3〜24文字で入力してください。後から変更できます。", usernamePlaceholder:"例: owl_friend", usernameSaving:"保存中…", createUsername:"ユーザー名を作成", signOut:"ログアウト", usernameInvalid:"英字、数字、アンダースコアを3〜24文字で入力してください。", usernameSaveFailed:"ユーザー名を保存できませんでした。", showPassword:"表示", hidePassword:"隠す", or:"または" }
};

export const CHANNEL_TRANSLATIONS_ASIAN: Partial<Record<AppLanguage, TextPack>> = {
  "zh-CN": {
    channels:"频道", feed:"频道动态", allChannels:"所有频道", invite:"邀请", invitePlaceholder:"邀请 @用户名",
    inviteSent:"邀请已发送。", inviteError:"无法邀请成员。", postPlaceholder:"为订阅者撰写公告…", publishPost:"发布动态",
    noPosts:"暂无动态。成为第一个发布更新的人。", admin:"频道管理员", createChannel:"创建频道",
    channelName:"频道名称", channelUsername:"@频道用户名", channelDescription:"频道介绍（可选）",
    privateChannel:"私人频道（仅限邀请）", discoverChannels:"发现频道", noPublicChannels:"暂无公开频道。创建第一个频道吧。",
    publicChannel:"公开 HangOwler 频道", owner:"所有者", leave:"退出", acceptInvite:"接受邀请",
    subscribe:"订阅", inviteOnly:"仅限邀请", groupInvitations:"群组邀请", invitedBy:"邀请人", accept:"接受", decline:"拒绝"
  },
  "zh-TW": {
    channels:"頻道", feed:"頻道動態", allChannels:"所有頻道", invite:"邀請", invitePlaceholder:"邀請 @使用者名稱",
    inviteSent:"邀請已送出。", inviteError:"無法邀請成員。", postPlaceholder:"為訂閱者撰寫公告…", publishPost:"發布貼文",
    noPosts:"目前沒有貼文。成為第一個發布更新的人吧。", admin:"頻道管理員", createChannel:"建立頻道",
    channelName:"頻道名稱", channelUsername:"@頻道使用者名稱", channelDescription:"頻道介紹（選填）",
    privateChannel:"私人頻道（僅限邀請）", discoverChannels:"探索頻道", noPublicChannels:"目前沒有公開頻道。建立第一個頻道吧。",
    publicChannel:"公開 HangOwler 頻道", owner:"擁有者", leave:"離開", acceptInvite:"接受邀請",
    subscribe:"訂閱", inviteOnly:"僅限邀請", groupInvitations:"群組邀請", invitedBy:"邀請者", accept:"接受", decline:"拒絕"
  },
  ko: {
    channels:"채널", feed:"채널 피드", allChannels:"모든 채널", invite:"초대", invitePlaceholder:"@사용자 이름 초대",
    inviteSent:"초대를 보냈습니다.", inviteError:"멤버를 초대할 수 없습니다.", postPlaceholder:"구독자에게 공지 작성…", publishPost:"게시물 게시",
    noPosts:"아직 게시물이 없습니다. 첫 업데이트를 게시해 보세요.", admin:"채널 관리자", createChannel:"채널 만들기",
    channelName:"채널 이름", channelUsername:"@채널 사용자 이름", channelDescription:"채널 소개(선택 사항)",
    privateChannel:"비공개 채널(초대 전용)", discoverChannels:"채널 탐색", noPublicChannels:"아직 공개 채널이 없습니다. 첫 채널을 만들어 보세요.",
    publicChannel:"공개 HangOwler 채널", owner:"소유자", leave:"나가기", acceptInvite:"초대 수락",
    subscribe:"구독", inviteOnly:"초대 전용", groupInvitations:"그룹 초대", invitedBy:"초대한 사람", accept:"수락", decline:"거절"
  },
  ja: {
    channels:"チャンネル", feed:"チャンネルフィード", allChannels:"すべてのチャンネル", invite:"招待", invitePlaceholder:"@ユーザー名を招待",
    inviteSent:"招待を送信しました。", inviteError:"メンバーを招待できませんでした。", postPlaceholder:"購読者へのお知らせを作成…", publishPost:"投稿を公開",
    noPosts:"投稿はまだありません。最初の更新を投稿しましょう。", admin:"チャンネル管理者", createChannel:"チャンネルを作成",
    channelName:"チャンネル名", channelUsername:"@チャンネルユーザー名", channelDescription:"チャンネルの説明（任意）",
    privateChannel:"プライベートチャンネル（招待制）", discoverChannels:"チャンネルを探す", noPublicChannels:"公開チャンネルはまだありません。最初のチャンネルを作成しましょう。",
    publicChannel:"公開 HangOwler チャンネル", owner:"オーナー", leave:"退出", acceptInvite:"招待を承認",
    subscribe:"購読", inviteOnly:"招待制", groupInvitations:"グループへの招待", invitedBy:"招待者", accept:"承認", decline:"拒否"
  }
};

export const GROUP_PANEL_TRANSLATIONS_ASIAN: Partial<Record<AppLanguage, TextPack>> = {
  "zh-CN": { membersTitle:"群组成员", closeMembers:"关闭成员列表", loadingMembers:"正在加载成员…", noMembers:"未找到成员。", invitePlaceholder:"通过 @用户名邀请", adding:"正在添加…", invite:"邀请", inviteSent:"邀请已发送。对方接受后才能加入。", inviteError:"无法邀请此人。" },
  "zh-TW": { membersTitle:"群組成員", closeMembers:"關閉成員清單", loadingMembers:"正在載入成員…", noMembers:"找不到成員。", invitePlaceholder:"透過 @使用者名稱邀請", adding:"正在新增…", invite:"邀請", inviteSent:"邀請已送出。對方必須接受才能加入。", inviteError:"無法邀請此人。" },
  ko: { membersTitle:"그룹 멤버", closeMembers:"멤버 닫기", loadingMembers:"멤버 불러오는 중…", noMembers:"멤버를 찾을 수 없습니다.", invitePlaceholder:"@사용자 이름으로 초대", adding:"추가 중…", invite:"초대", inviteSent:"초대를 보냈습니다. 참여하려면 상대방이 수락해야 합니다.", inviteError:"이 사용자를 초대할 수 없습니다." },
  ja: { membersTitle:"グループメンバー", closeMembers:"メンバーを閉じる", loadingMembers:"メンバーを読み込み中…", noMembers:"メンバーが見つかりません。", invitePlaceholder:"@ユーザー名で招待", adding:"追加中…", invite:"招待", inviteSent:"招待を送信しました。参加するには相手の承認が必要です。", inviteError:"このユーザーを招待できませんでした。" }
};
