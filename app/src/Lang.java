package dev.warage.smoothos;

import java.util.Locale;

/**
 * The words on the screen. Upstream sentences have Korean and English; SmoothOS's own screens
 * (the ColorOS 17 refresh-rate work) carry all six languages: 한국어, English, 简体中文, 繁體中文, 日本語, ไทย.
 * The diagnostics stay Korean (tools/feedback reads them).
 */
final class Lang {
    /** "system" or one of Vrr.LANGUAGES; set from the settings before the screen is built. */
    static volatile String chosen = "system";

    static void set(String code) {
        chosen = code == null || code.isEmpty() ? "system" : code;
    }

    /** One of: ko, en, zh-CN, zh-TW, ja, th. */
    static String resolved() {
        final String c = chosen;
        if (c != null && !c.equals("system")) {
            if (c.startsWith("zh")) return c.contains("TW") || c.contains("HK") || c.contains("Hant") ? "zh-TW" : "zh-CN";
            if (c.startsWith("ja")) return "ja";
            if (c.startsWith("th")) return "th";
            if (c.startsWith("ko")) return "ko";
            return "en";
        }
        final Locale l = Locale.getDefault();
        final String lang = l.getLanguage();
        if (lang.equals("ko")) return "ko";
        if (lang.equals("ja")) return "ja";
        if (lang.equals("th")) return "th";
        if (lang.startsWith("zh")) {
            final String country = l.getCountry();
            return country.equals("TW") || country.equals("HK") || country.equals("MO") || l.getScript().contains("Hant") ? "zh-TW" : "zh-CN";
        }
        return "en";
    }

    static boolean korean() {
        return resolved().equals("ko");
    }

    static String t(String korean, String english) {
        return korean() ? korean : english;
    }

    /** Korean-only text for the diagnostics (which tools/feedback reads in Korean). Kept here so tools/lang_test.py sees it. */
    static String ko(String korean) {
        return korean;
    }

    /** Korean sentences that were written down or came from the broker, which does not know the app's language. */
    private static final String[][] TOLD = {
            {"정식 앱이 보간하고 있어 베타는 쉽니다. 베타를 쓰려면 정식 앱을 끄세요.", "The ordinary app is interpolating, so the beta rests. Turn the ordinary app off to use the beta."},
            {"시험 엔진이 계속 멈춰 앱에 든 엔진으로 돌아왔습니다: ", "The trial engine kept stopping, so the one in the app is back: "},
            {"화면 정보를 읽지 못했습니다: ", "Could not read the display information: "},
            {"시작하지 못했습니다: ", "Could not start: "},
            {"보간이 계속 멈춰 중단했습니다: ", "Interpolation kept stopping, so it was turned off: "},
            {"이 기기의 GPU에 보간에 필요한 기능이 없어 쓸 수 없습니다: ", "The GPU of this device lacks something interpolation needs, so it cannot be used: "},
            {"보간이 멈춰 다시 시작합니다: ", "Interpolation stopped and is starting again: "},
            {" (종료 코드 ", " (exit code "},
            {"연결 프로그램 종료 (무선 디버깅을 끈 직후)", "helper ended (right after wireless debugging was turned off)"},
            {"연결 프로그램 종료", "helper ended"},
            {"연결 프로그램 응답 없음", "helper did not answer"}};

    static String told(String s) {
        if (!korean()) for (String[] w : TOLD) s = s.replace(w[0], w[1]);
        return s;
    }

    /**
     * SmoothOS's own screens in six languages. Column order: ko, en, zh-CN, zh-TW, ja, th.
     * (src/tools/lang_test.py skips this file; a unit test checks that every row has six non-empty cells.)
     */
    private static final String[][] SIX = {
            {"tab_home", "홈", "Home", "主页", "首頁", "ホーム", "หน้าหลัก"},
            {"tab_smooth", "120Hz", "120Hz", "120Hz", "120Hz", "120Hz", "120Hz"},
            {"tab_picture", "화질", "Picture", "画质", "畫質", "画質", "คุณภาพ"},
            {"tab_lab", "실험", "Lab", "实验", "實驗", "実験", "ทดลอง"},
            {"tab_connection", "연결", "Connect", "连接", "連接", "接続", "เชื่อมต่อ"},
            {"tab_app", "정보", "Info", "关于", "關於", "情報", "ข้อมูล"},

            {"s_title", "SmoothOS · 120Hz", "SmoothOS · 120Hz", "SmoothOS · 120Hz", "SmoothOS · 120Hz", "SmoothOS · 120Hz", "SmoothOS · 120Hz"},
            {"s_badge_root", "임시 루팅(su) — TouchIdle 완전 해제 가능", "Temporary root (su) — TouchIdle can be fully disabled", "临时 root (su) — 可完全关闭 TouchIdle", "臨時 root (su) — 可完全關閉 TouchIdle", "一時 root (su) — TouchIdle を完全に無効化可能", "รูทชั่วคราว (su) — ปิด TouchIdle ได้สมบูรณ์"},
            {"s_badge_noroot", "비루팅(순정) — 기본 보간 + 주사율 방어", "No root (stock) — interpolation + refresh-rate defence", "免 root (原厂) — 基础插帧 + 刷新率防护", "免 root (原廠) — 基本補幀 + 刷新率防護", "非 root (純正) — 基本補間 + リフレッシュレート防御", "ไม่รูท (สต็อก) — แทรกเฟรมพื้นฐาน + ป้องกันรีเฟรชเรต"},
            {"s_limit_notice", "비루팅(순정)에서는 ColorOS 17의 TouchIdle 정책이 system_server가 부팅 때 읽는 읽기 전용 설정이라 완전히 끌 수 없습니다. 마지막 터치 후 2.5~3.5초가 지나면 패널은 120Hz여도 그리는 속도(SW)만 60Hz로 떨어질 수 있습니다. 아래 주사율 방어(120Hz 투표·설정·자동 재투표)로 최대한 버팁니다.", "Without root the ColorOS 17 TouchIdle policy is a read-only setting that system_server reads once at boot, so it cannot be turned off completely. About 2.5–3.5 s after the last touch the panel may stay at 120 Hz while drawing (SW) falls to 60 Hz. The refresh-rate defence below (120 Hz vote, settings, automatic re-vote) holds it as far as possible.", "未 root 时，ColorOS 17 的 TouchIdle 策略是 system_server 在开机时只读取一次的只读配置，无法彻底关闭。最后一次触摸约 2.5~3.5 秒后，面板虽为 120Hz，绘制速度 (SW) 仍可能掉到 60Hz。可用下方的刷新率防护（120Hz 投票、设置、自动重投）尽量维持。", "未 root 時，ColorOS 17 的 TouchIdle 策略是 system_server 於開機時只讀取一次的唯讀設定，無法完全關閉。最後一次觸控約 2.5~3.5 秒後，面板雖為 120Hz，繪製速度 (SW) 仍可能掉到 60Hz。可用下方的刷新率防護（120Hz 投票、設定、自動重投）盡量維持。", "非 root では ColorOS 17 の TouchIdle は system_server が起動時に一度だけ読む読み取り専用の設定なので、完全には切れません。最後のタッチから約 2.5〜3.5 秒後に、パネルは 120Hz のまま描画 (SW) だけ 60Hz に落ちることがあります。下のリフレッシュレート防御（120Hz 投票・設定・自動再投票）でできる限り抑えます。", "เมื่อไม่รูท นโยบาย TouchIdle ของ ColorOS 17 เป็นค่าที่ system_server อ่านครั้งเดียวตอนบูตและแก้ไม่ได้ จึงปิดให้สนิทไม่ได้ หลังแตะครั้งสุดท้ายราว 2.5–3.5 วินาที แผงอาจยังเป็น 120Hz แต่ความเร็วการวาด (SW) ตกลงไป 60Hz ได้ ส่วนการป้องกันด้านล่าง (โหวต 120Hz ตั้งค่า โหวตซ้ำอัตโนมัติ) ช่วยพยุงไว้เท่าที่ทำได้"},
            {"s_status_mode", "현재 모드", "Current mode", "当前模式", "目前模式", "現在のモード", "โหมดปัจจุบัน"},
            {"s_status_touchidle", "TouchIdle 상태", "TouchIdle state", "TouchIdle 状态", "TouchIdle 狀態", "TouchIdle 状態", "สถานะ TouchIdle"},
            {"s_status_rate", "현재 주사율", "Current refresh rate", "当前刷新率", "目前刷新率", "現在のリフレッシュレート", "รีเฟรชเรตปัจจุบัน"},
            {"s_status_mount", "TouchIdle 패치 마운트", "TouchIdle patch mount", "TouchIdle 补丁挂载", "TouchIdle 修補掛載", "TouchIdle パッチのマウント", "การเมานต์แพตช์ TouchIdle"},
            {"s_status_su", "임시 루팅(su)", "Temporary root (su)", "临时 root (su)", "臨時 root (su)", "一時 root (su)", "รูทชั่วคราว (su)"},
            {"s_unverified", "OPD2515 ColorOS 17 실기기 검증 전 — 코드·단위 테스트만 확인됨", "Not yet verified on a real OPD2515 ColorOS 17 — only code and unit tests", "尚未在 OPD2515 ColorOS 17 真机验证 — 仅通过代码与单元测试", "尚未在 OPD2515 ColorOS 17 實機驗證 — 僅通過程式碼與單元測試", "OPD2515 ColorOS 17 の実機では未検証 — コードと単体テストのみ確認済み", "ยังไม่ทดสอบบนเครื่อง OPD2515 ColorOS 17 จริง — ตรวจแล้วเฉพาะโค้ดและยูนิตเทสต์"},
            {"s_reread", "진단 새로 읽기", "Read diagnostics again", "重新读取诊断", "重新讀取診斷", "診断を読み直す", "อ่านการวินิจฉัยใหม่"},
            {"s_reading", "읽는 중…", "Reading…", "正在读取…", "正在讀取…", "読み込み中…", "กำลังอ่าน…"},

            {"s_touch_fold", "TouchIdle 해제 — 임시 루팅(su)", "Disable TouchIdle — temporary root (su)", "关闭 TouchIdle — 临时 root (su)", "關閉 TouchIdle — 臨時 root (su)", "TouchIdle を無効化 — 一時 root (su)", "ปิด TouchIdle — รูทชั่วคราว (su)"},
            {"s_touch_how", "원본 /my_product/etc/oplus_vrr_config.json 은 덮어쓰지 않습니다. 사본에서 touch_idle · hw_enable · sw_enable · touch_frame_change 를 모두 false로 바꾸고, nsenter -t 1 -m bind-mount 뒤 소프트 리부팅(zygote 재시작)을 보냅니다. 완전 재부팅하면 마운트가 풀려 순정으로 돌아옵니다. 키가 없거나 true/false가 아니면 아무것도 바꾸지 않고 중단합니다.", "The original /my_product/etc/oplus_vrr_config.json is never overwritten. A copy turns touch_idle, hw_enable, sw_enable and touch_frame_change into false, is bind-mounted in PID 1's mount namespace with nsenter -t 1 -m, then a soft reboot (zygote restart) is sent. A full reboot drops the mount and returns to stock. If a key is missing or is not true/false, nothing is changed and the patch stops.", "不会覆盖原文件 /my_product/etc/oplus_vrr_config.json。先在副本中把 touch_idle、hw_enable、sw_enable、touch_frame_change 全部改为 false，再用 nsenter -t 1 -m bind-mount，然后发送软重启（重启 zygote）。完全重启后挂载解除，恢复原厂。若缺少任一键或不是 true/false，则不做任何修改并中止。", "不會覆寫原檔 /my_product/etc/oplus_vrr_config.json。先在副本中把 touch_idle、hw_enable、sw_enable、touch_frame_change 全部改為 false，再用 nsenter -t 1 -m bind-mount，然後傳送軟重啟（重啟 zygote）。完整重開機後掛載解除，恢復原廠。若缺少任一鍵或不是 true/false，則不做任何修改並中止。", "元の /my_product/etc/oplus_vrr_config.json は上書きしません。コピーで touch_idle・hw_enable・sw_enable・touch_frame_change をすべて false にし、nsenter -t 1 -m でバインドマウントしてからソフトリブート（zygote 再起動）を送ります。完全再起動でマウントは外れ純正に戻ります。キーが無い、または true/false でない場合は何も変更せず中止します。", "ไม่เขียนทับไฟล์ต้นฉบับ /my_product/etc/oplus_vrr_config.json แต่จะแก้สำเนาให้ touch_idle, hw_enable, sw_enable, touch_frame_change เป็น false ทั้งหมด แล้ว bind-mount ด้วย nsenter -t 1 -m จากนั้นส่งรีบูตแบบซอฟต์ (รีสตาร์ต zygote) รีบูตเต็มจะถอดเมานต์และกลับเป็นสต็อก หากคีย์ใดหายหรือไม่ใช่ true/false จะไม่แก้อะไรและหยุดทันที"},
            {"s_keys_check", "키 검사", "Key check", "键检查", "鍵檢查", "キー確認", "ตรวจคีย์"},
            {"s_keys_missing", "필수 키가 없어 안전하게 중단합니다: ", "Required keys are missing, so the patch stops safely: ", "缺少必需键，已安全中止：", "缺少必要鍵，已安全中止：", "必須キーが無いため安全に中止しました: ", "ไม่มีคีย์ที่จำเป็น จึงหยุดอย่างปลอดภัย: "},
            {"s_apply_btn", "TouchIdle 해제 적용 (마운트 + 소프트 리부팅)", "Apply TouchIdle unlock (mount + soft reboot)", "应用 TouchIdle 解锁（挂载 + 软重启）", "套用 TouchIdle 解鎖（掛載 + 軟重啟）", "TouchIdle 解除を適用（マウント + ソフトリブート）", "ใช้การปลด TouchIdle (เมานต์ + รีบูตซอฟต์)"},
            {"s_restore_btn", "원탭 복원 (umount + 소프트 리부팅)", "One-tap restore (umount + soft reboot)", "一键恢复（umount + 软重启）", "一鍵還原（umount + 軟重啟）", "ワンタップ復元（umount + ソフトリブート）", "คืนค่าคลิกเดียว (umount + รีบูตซอฟต์)"},
            {"s_reboot_btn", "소프트 리부팅만 보내기", "Send soft reboot only", "仅发送软重启", "僅傳送軟重啟", "ソフトリブートだけ送る", "ส่งรีบูตซอฟต์อย่างเดียว"},
            {"s_apply_q", "TouchIdle를 해제할까요?", "Disable TouchIdle?", "要关闭 TouchIdle 吗？", "要關閉 TouchIdle 嗎？", "TouchIdle を無効にしますか？", "ปิด TouchIdle หรือไม่"},
            {"s_apply_msg", "검증된 사본을 /my_product/etc/oplus_vrr_config.json 에 bind-mount하고 소프트 리부팅합니다. 화면이 10~20초 동안 꺼졌다 켜질 수 있으며, 완전 재부팅은 아닙니다. 원본은 그대로 남습니다.", "The validated copy is bind-mounted over /my_product/etc/oplus_vrr_config.json and a soft reboot is sent. The screen may go dark for 10–20 seconds; this is not a full reboot. The original stays untouched.", "会把验证过的副本 bind-mount 到 /my_product/etc/oplus_vrr_config.json 并发送软重启。屏幕可能黑屏 10~20 秒后恢复，这不是完全重启。原文件保持不变。", "會把驗證過的副本 bind-mount 到 /my_product/etc/oplus_vrr_config.json 並傳送軟重啟。螢幕可能黑屏 10~20 秒後恢復，這不是完整重開機。原檔保持不變。", "検証済みのコピーを /my_product/etc/oplus_vrr_config.json にバインドマウントし、ソフトリブートを送ります。画面が 10〜20 秒消えて戻ることがあります（完全再起動ではありません）。元ファイルはそのままです。", "จะ bind-mount สำเนาที่ตรวจแล้วทับ /my_product/etc/oplus_vrr_config.json และส่งรีบูตซอฟต์ หน้าจออาจดับ 10–20 วินาทีแล้วกลับมา (ไม่ใช่รีบูตเต็ม) ไฟล์ต้นฉบับยังอยู่ครบ"},
            {"s_restore_q", "TouchIdle 패치를 복원할까요?", "Restore TouchIdle patch?", "要恢复 TouchIdle 补丁吗？", "要還原 TouchIdle 修補嗎？", "TouchIdle パッチを戻しますか？", "คืนค่าแพตช์ TouchIdle หรือไม่"},
            {"s_restore_msg", "PID 1 마운트 네임스페이스에서 bind-mount를 해제(umount)한 뒤 소프트 리부팅해서 순정 설정을 다시 읽게 합니다.", "Unmounts the bind-mount in PID 1's mount namespace and sends a soft reboot so the stock settings are read again.", "在 PID 1 挂载命名空间中解除 bind-mount（umount），再软重启以重新读取原厂设置。", "在 PID 1 掛載命名空間中解除 bind-mount（umount），再軟重啟以重新讀取原廠設定。", "PID 1 のマウント名前空間で bind-mount を外し（umount）、ソフトリブートで純正設定を読み直させます。", "ถอด bind-mount (umount) ในเนมสเปซเมานต์ของ PID 1 แล้วส่งรีบูตซอฟต์ให้อ่านค่าสต็อกใหม่"},
            {"s_reboot_q", "소프트 리부팅할까요?", "Soft reboot?", "要软重启吗？", "要軟重啟嗎？", "ソフトリブートしますか？", "รีบูตแบบซอฟต์หรือไม่"},
            {"s_reboot_msg", "zygote만 다시 시작합니다(화면이 10~20초 꺼짐).", "Restarts only zygote (screen dark for 10–20 s).", "只重启 zygote（屏幕会黑 10~20 秒）。", "只重啟 zygote（螢幕會黑 10~20 秒）。", "zygote だけを再起動します（画面が 10〜20 秒消えます）。", "รีสตาร์ตเฉพาะ zygote (จอดับ 10–20 วินาที)"},
            {"s_root_missing", "임시 루팅(su)을 찾지 못했습니다. Shark-en 등으로 임시 루팅한 뒤 KernelSU에서 SmoothOS를 허용하세요. 비루팅에서는 아래 주사율 방어를 쓰세요.", "Temporary root (su) was not found. Temporarily root with Shark-en, allow SmoothOS in KernelSU, then try again. Without root, use the refresh-rate defence below.", "未找到临时 root (su)。请先用 Shark-en 等临时 root，并在 KernelSU 中允许 SmoothOS。未 root 时请使用下方的刷新率防护。", "找不到臨時 root (su)。請先用 Shark-en 等臨時 root，並在 KernelSU 中允許 SmoothOS。未 root 時請使用下方的刷新率防護。", "一時 root (su) が見つかりません。Shark-en などで一時 root し、KernelSU で SmoothOS を許可してください。非 root では下のリフレッシュレート防御を使ってください。", "ไม่พบรูทชั่วคราว (su) ให้รูทชั่วคราวด้วย Shark-en แล้วอนุญาต SmoothOS ใน KernelSU หากไม่รูทให้ใช้การป้องกันรีเฟรชเรตด้านล่าง"},
            {"s_noroot_q", "비루팅에서는 TouchIdle을 끌 수 없습니다", "TouchIdle cannot be turned off without root", "未 root 时无法关闭 TouchIdle", "未 root 時無法關閉 TouchIdle", "非 root では TouchIdle を切れません", "ไม่รูทจะปิด TouchIdle ไม่ได้"},
            {"s_noroot_msg", "oplus_vrr_config.json은 읽기 전용 파티션에 있고 시스템이 부팅 때 한 번 읽습니다. 루팅 없이는 수정·마운트가 불가능해 비루팅에서는 '기본 보간 + 주사율 방어'까지만 제공합니다.", "oplus_vrr_config.json lives on a read-only partition and is read once at boot. Without root it cannot be changed or mounted, so no-root mode offers basic interpolation plus refresh-rate defence only.", "oplus_vrr_config.json 位于只读分区，系统开机时只读取一次。未 root 无法修改或挂载，因此免 root 仅提供“基础插帧 + 刷新率防护”。", "oplus_vrr_config.json 位於唯讀分割區，系統開機時只讀取一次。未 root 無法修改或掛載，因此免 root 僅提供「基本補幀 + 刷新率防護」。", "oplus_vrr_config.json は読み取り専用パーティションにあり、起動時に一度だけ読まれます。非 root では変更もマウントもできないため、基本補間とリフレッシュレート防御のみ提供します。", "oplus_vrr_config.json อยู่ในพาร์ทิชันอ่านอย่างเดียวและระบบอ่านครั้งเดียวตอนบูต หากไม่รูทจะแก้หรือเมานต์ไม่ได้ โหมดไม่รูทจึงให้แค่แทรกเฟรมพื้นฐาน + ป้องกันรีเฟรชเรต"},
            {"s_working", "처리 중…", "Working…", "处理中…", "處理中…", "処理中…", "กำลังทำงาน…"},
            {"s_apply_ok", "마운트했습니다. 소프트 리부팅을 보냈습니다.", "Mounted. Soft reboot sent.", "已挂载并发送软重启。", "已掛載並傳送軟重啟。", "マウントし、ソフトリブートを送りました。", "เมานต์แล้วและส่งรีบูตซอฟต์แล้ว"},
            {"s_apply_bad", "적용하지 못했습니다: ", "Could not apply: ", "无法应用：", "無法套用：", "適用できませんでした: ", "ใช้ไม่ได้: "},
            {"s_restore_ok", "마운트를 해제하고 소프트 리부팅을 보냈습니다.", "Unmounted and sent a soft reboot.", "已卸载并发送软重启。", "已卸載並傳送軟重啟。", "マウントを外しソフトリブートを送りました。", "ถอดเมานต์และส่งรีบูตซอฟต์แล้ว"},
            {"s_restore_bad", "복원하지 못했습니다: ", "Could not restore: ", "无法恢复：", "無法還原：", "復元できませんでした: ", "คืนค่าไม่ได้: "},
            {"s_reboot_ok", "소프트 리부팅을 보냈습니다.", "Soft reboot sent.", "已发送软重启。", "已傳送軟重啟。", "ソフトリブートを送りました。", "ส่งรีบูตซอฟต์แล้ว"},
            {"s_reboot_bad", "소프트 리부팅 실패: ", "Soft reboot failed: ", "软重启失败：", "軟重啟失敗：", "ソフトリブート失敗: ", "รีบูตซอฟต์ล้มเหลว: "},

            {"s_defence_fold", "주사율 방어 — 120Hz 투표 · 설정 (비루팅 공통)", "Refresh-rate defence — 120 Hz vote & settings (no root too)", "刷新率防护 — 120Hz 投票与设置（免 root 通用）", "刷新率防護 — 120Hz 投票與設定（免 root 通用）", "リフレッシュレート防御 — 120Hz 投票・設定（非 root 共通）", "ป้องกันรีเฟรชเรต — โหวต 120Hz และตั้งค่า (ใช้ได้ทั้งไม่รูท)"},
            {"s_defence_how", "보간 프로그램(adb 셸 권한) 또는 su로 실행합니다. 보간이 연결되어 있으면 비루팅에서도 바로 동작합니다.", "Runs through the interpolation helper (adb shell rights) or su. It works without root as soon as the helper is connected.", "通过插帧助手（adb shell 权限）或 su 执行。只要插帧已连接，免 root 也可直接使用。", "透過補幀助手（adb shell 權限）或 su 執行。只要補幀已連接，免 root 也可直接使用。", "補間ヘルパー（adb シェル権限）または su で実行します。補間が接続されていれば非 root でもそのまま動きます。", "ทำงานผ่านตัวช่วยแทรกเฟรม (สิทธิ์ adb shell) หรือ su ใช้ได้ทันทีเมื่อไม่รูทหากตัวช่วยเชื่อมต่ออยู่"},
            {"s_vote_on", "120Hz 투표 보내기 (service call oplusscreenmode 4 i32 1 i32 3)", "Send 120 Hz vote (service call oplusscreenmode 4 i32 1 i32 3)", "发送 120Hz 投票（service call oplusscreenmode 4 i32 1 i32 3）", "傳送 120Hz 投票（service call oplusscreenmode 4 i32 1 i32 3）", "120Hz 投票を送る（service call oplusscreenmode 4 i32 1 i32 3）", "ส่งโหวต 120Hz (service call oplusscreenmode 4 i32 1 i32 3)"},
            {"s_vote_off", "120Hz 투표 해제 (i32 0 i32 3)", "Release 120 Hz vote (i32 0 i32 3)", "解除 120Hz 投票（i32 0 i32 3）", "解除 120Hz 投票（i32 0 i32 3）", "120Hz 投票を解除（i32 0 i32 3）", "ยกเลิกโหวต 120Hz (i32 0 i32 3)"},
            {"s_vote_need", "보간 연결 또는 임시 루팅(su)이 필요합니다.", "Needs the interpolation helper or temporary root (su).", "需要插帧连接或临时 root (su)。", "需要補幀連接或臨時 root (su)。", "補間ヘルパーか一時 root (su) が必要です。", "ต้องมีตัวช่วยแทรกเฟรมหรือรูทชั่วคราว (su)"},
            {"s_vote_sent", "120Hz 투표를 보냈습니다.", "120 Hz vote sent.", "已发送 120Hz 投票。", "已傳送 120Hz 投票。", "120Hz 投票を送りました。", "ส่งโหวต 120Hz แล้ว"},
            {"s_vote_bad", "투표 실패: ", "Vote failed: ", "投票失败：", "投票失敗：", "投票に失敗: ", "โหวตไม่สำเร็จ: "},
            {"s_auto_revote", "보간 중 60Hz 드롭 시 자동 재투표", "Automatic re-vote when 60 Hz drops during interpolation", "插帧中掉到 60Hz 时自动重投", "補幀中掉到 60Hz 時自動重投", "補間中に 60Hz へ落ちたら自動で再投票", "โหวตซ้ำอัตโนมัติเมื่อหล่นเป็น 60Hz ระหว่างแทรกเฟรม"},
            {"s_auto_revote_about", "화면이 켜져 있고 보간 중일 때 현재 주사율이 최대치의 75% 아래로 떨어지면 쿨다운 뒤 120Hz 투표를 다시 보냅니다. 배터리 15% 미만(충전 중 제외), 10분에 8회 초과면 멈춥니다.", "While the screen is on and interpolating, a rate below 75% of the panel maximum invites the 120 Hz vote again after the cooldown. It stops below 15% battery (unless charging) and after 8 votes in 10 minutes.", "屏幕开启且正在插帧时，若当前刷新率低于最大值 75%，会在冷却后重新发送 120Hz 投票。电量低于 15%（充电时除外）或 10 分钟内超过 8 次会停止。", "螢幕開啟且正在補幀時，若目前刷新率低於最大值 75%，會在冷卻後重新傳送 120Hz 投票。電量低於 15%（充電時除外）或 10 分鐘內超過 8 次會停止。", "画面が点灯し補間中に、現在のレートが最大値の 75% 未満へ落ちたらクールダウン後に 120Hz 投票を再送します。バッテリー 15% 未満（充電中を除く）、10 分に 8 回を超えたら止まります。", "ขณะจอเปิดและกำลังแทรกเฟรม หากรีเฟรชเรตต่ำกว่า 75% ของค่าสูงสุด จะส่งโหวต 120Hz ซ้ำหลังพ้นคูลดาวน์ หยุดเมื่อแบตต่ำกว่า 15% (ยกเว้นกำลังชาร์จ) และเมื่อโหวตเกิน 8 ครั้งใน 10 นาที"},
            {"s_cooldown", "재투표 쿨다운", "Re-vote cooldown", "重投冷却", "重投冷卻", "再投票クールダウン", "คูลดาวน์โหวตซ้ำ"},
            {"s_cooldown_option", "%1$d초", "%1$d s", "%1$d 秒", "%1$d 秒", "%1$d 秒", "%1$d วินาที"},
            {"s_revote_stats", "자동 재투표: 최근 %1$d회 / 마지막 투표 %2$s", "Auto re-vote: %1$d recent / last vote %2$s", "自动重投：最近 %1$d 次 / 上次投票 %2$s", "自動重投：最近 %1$d 次 / 上次投票 %2$s", "自動再投票: 直近 %1$d 回 / 最後の投票 %2$s", "โหวตซ้ำอัตโนมัติ: ล่าสุด %1$d ครั้ง / โหวตล่าสุด %2$s"},
            {"s_force_floor", "force_pad_floor_fps (유휴 하한)", "force_pad_floor_fps (idle floor)", "force_pad_floor_fps（空闲下限）", "force_pad_floor_fps（閒置下限）", "force_pad_floor_fps（アイドル下限）", "force_pad_floor_fps (ขอบล่างตอนพักจอ)"},
            {"s_force_floor_about", "0 = ColorOS 기본(유휴 50Hz), 60 = 유휴 하한 60Hz. ColorOS는 이 값으로 유휴 주사율을 최대 60Hz까지만 올립니다. 120Hz 유지 용도로는 쓸 수 없습니다.", "0 = ColorOS default (50 Hz idle), 60 = 60 Hz idle floor. ColorOS lifts the idle rate only up to 60 Hz with this key; it cannot hold 120 Hz.", "0 = ColorOS 默认（空闲 50Hz），60 = 空闲下限 60Hz。ColorOS 用此键最多只能把空闲刷新率提到 60Hz，不能用来维持 120Hz。", "0 = ColorOS 預設（閒置 50Hz），60 = 閒置下限 60Hz。ColorOS 用此鍵最多只能把閒置刷新率提到 60Hz，不能用來維持 120Hz。", "0 = ColorOS 既定（アイドル 50Hz）、60 = アイドル下限 60Hz。ColorOS はこのキーでアイドルレートを最大 60Hz までしか上げられず、120Hz の維持には使えません。", "0 = ค่าเริ่มต้น ColorOS (พักจอ 50Hz), 60 = ขอบล่างตอนพักจอ 60Hz ColorOS ยกได้สูงสุด 60Hz ด้วยคีย์นี้ ใช้คง 120Hz ไม่ได้"},
            {"s_settings_title", "주사율 설정값 읽기 · 적용 · 원상복구", "Read, apply and restore refresh-rate settings", "读取、应用与恢复刷新率设置", "讀取、套用與還原刷新率設定", "リフレッシュレート設定の読み取り・適用・復元", "อ่าน ใช้ และคืนค่าการตั้งค่ารีเฟรชเรต"},
            {"s_settings_about", "ColorOS 17은 peak_refresh_rate를 120.00001로, min_refresh_rate가 60을 넘으면 0으로 되돌리는 경우가 있습니다(해외 보고). 적용해도 시스템이 덮어쓸 수 있습니다. 0 = 해제. 처음 '적용'할 때 원래값을 저장해 두고 '원상복구'로 되돌립니다. 또한 120Hz 투표를 보내면 ColorOS가 peak_refresh_rate를 투표값에 맞춰 자동으로 올리므로(overridePeakRefreshRateIfNeed) 투표 뒤에 peak를 따로 고칠 필요는 없습니다.", "ColorOS 17 resets peak_refresh_rate to 120.00001 and min_refresh_rate above 60 back to 0 in some reports. The system may overwrite these even after applying. 0 = unset. The first Apply saves the original values, and Restore writes them back. Also, after a 120 Hz vote ColorOS raises peak_refresh_rate by itself to match the vote (overridePeakRefreshRateIfNeed), so peak does not need to be set by hand after a vote.", "据报道 ColorOS 17 会把 peak_refresh_rate 改回 120.00001，并在 min_refresh_rate 高于 60 时重置为 0。应用后系统仍可能覆盖。0 = 解除。首次“应用”会保存原值，“恢复”可写回。另外，发送 120Hz 投票后 ColorOS 会自动把 peak_refresh_rate 提升到投票值（overridePeakRefreshRateIfNeed），投票后不必再手动修改 peak。", "據報導 ColorOS 17 會把 peak_refresh_rate 改回 120.00001，並在 min_refresh_rate 高於 60 時重設為 0。套用後系統仍可能覆蓋。0 = 解除。首次「套用」會儲存原值，「還原」可寫回。另外，傳送 120Hz 投票後 ColorOS 會自動把 peak_refresh_rate 提升到投票值（overridePeakRefreshRateIfNeed），投票後不必再手動修改 peak。", "ColorOS 17 は peak_refresh_rate を 120.00001 に、min_refresh_rate が 60 を超えると 0 に戻すことがあると報告されています。適用後もシステムが上書きする場合があります。0 = 解除。最初の「適用」で元の値を保存し、「復元」で書き戻します。また、120Hz 投票を送ると ColorOS が peak_refresh_rate を投票値に合わせて自動で上げるため（overridePeakRefreshRateIfNeed）、投票後に peak を手で直す必要はありません。", "มีรายงานว่า ColorOS 17 ตั้ง peak_refresh_rate กลับเป็น 120.00001 และรีเซ็ต min_refresh_rate ที่เกิน 60 กลับเป็น 0 ระบบอาจเขียนทับได้แม้ใช้แล้ว 0 = ยกเลิก ครั้งแรกที่กดใช้จะบันทึกค่าเดิมไว้ และกดคืนค่าเพื่อเขียนกลับได้ นอกจากนี้หลังส่งโหวต 120Hz แล้ว ColorOS จะยก peak_refresh_rate ให้ตรงกับค่าโหวตเอง (overridePeakRefreshRateIfNeed) จึงไม่ต้องแก้ peak ด้วยมือหลังโหวต"},
            {"s_peak", "peak_refresh_rate (상한)", "peak_refresh_rate (upper limit)", "peak_refresh_rate（上限）", "peak_refresh_rate（上限）", "peak_refresh_rate（上限）", "peak_refresh_rate (ขีดสูงสุด)"},
            {"s_min", "min_refresh_rate (하한)", "min_refresh_rate (lower limit)", "min_refresh_rate（下限）", "min_refresh_rate（下限）", "min_refresh_rate（下限）", "min_refresh_rate (ขีดต่ำสุด)"},
            {"s_user", "user_refresh_rate (사용자 고정)", "user_refresh_rate (user fixed)", "user_refresh_rate（用户固定）", "user_refresh_rate（使用者固定）", "user_refresh_rate（ユーザー固定）", "user_refresh_rate (ผู้ใช้กำหนด)"},
            {"s_oplus", "oplus_customize_screen_refresh_rate (0 자동 · 1 90 · 2 60 · 3 120)", "oplus_customize_screen_refresh_rate (0 auto · 1 90 · 2 60 · 3 120)", "oplus_customize_screen_refresh_rate（0 自动 · 1 90 · 2 60 · 3 120）", "oplus_customize_screen_refresh_rate（0 自動 · 1 90 · 2 60 · 3 120）", "oplus_customize_screen_refresh_rate（0 自動・1 90・2 60・3 120）", "oplus_customize_screen_refresh_rate (0 ออโต้ · 1 90 · 2 60 · 3 120)"},
            {"s_read_values", "현재값 읽기", "Read current values", "读取当前值", "讀取目前值", "現在値を読む", "อ่านค่าปัจจุบัน"},
            {"s_apply_values", "설정 적용", "Apply settings", "应用设置", "套用設定", "設定を適用", "ใช้การตั้งค่า"},
            {"s_vote_cleared", "120Hz 투표를 해제했습니다.", "120 Hz vote released.", "已解除 120Hz 投票。", "已解除 120Hz 投票。", "120Hz 投票を解除しました。", "ยกเลิกโหวต 120Hz แล้ว"},
            {"s_actual_label", "실제 활성 모드 (cmd display get-active-mode 0)", "Actual active mode (cmd display get-active-mode 0)", "实际活动模式（cmd display get-active-mode 0）", "實際啟用模式（cmd display get-active-mode 0）", "実際の有効モード（cmd display get-active-mode 0）", "โหมดที่ใช้งานจริง (cmd display get-active-mode 0)"},
            {"s_actual_short", "실제 활성 모드", "actual active mode", "实际活动模式", "實際啟用模式", "実際の有効モード", "โหมดใช้งานจริง"},
            {"s_vote_note", "120Hz 투표를 보냈다고 해서 실제 화면이 120Hz가 되는 것은 아닙니다. 터치 유휴·발열·앱 정책이 더 우선할 수 있으므로, 적용 직후 자동으로 다시 읽는 '실제 활성 모드'로 확인하세요.", "Sending the 120 Hz vote does not mean the panel is really at 120 Hz. Touch-idle, heat and app policy can take priority, so check 'Actual active mode', which is read again right after every action.", "发送 120Hz 投票并不代表屏幕实际运行在 120Hz。触摸空闲、发热和应用策略可能优先，请用每次操作后自动重新读取的“实际活动模式”确认。", "傳送 120Hz 投票不代表螢幕實際以 120Hz 執行。觸控閒置、發熱與應用程式策略可能優先，請用每次操作後自動重新讀取的「實際啟用模式」確認。", "120Hz 投票を送っても実際の画面が 120Hz になるとは限りません。タッチアイドル・発熱・アプリのポリシーが優先することがあるため、操作直後に自動で読み直す「実際の有効モード」で確認してください。", "การส่งโหวต 120Hz ไม่ได้แปลว่าจอจะทำงานที่ 120Hz จริง นโยบาย TouchIdle ความร้อน และแอปอาจมีลำดับความสำคัญสูงกว่า ให้ตรวจที่ 'โหมดใช้งานจริง' ซึ่งจะอ่านซ้ำอัตโนมัติหลังทุกการกระทำ"},
            {"s_request_accepted", "시스템이 요청을 받아들임(반환값 1)", "the system accepted the request (return 1)", "系统已接受请求（返回值 1）", "系統已接受請求（回傳值 1）", "システムが要求を受け付けました（戻り値 1）", "ระบบรับคำขอแล้ว (ค่าส่งกลับ 1)"},
            {"s_request_rejected", "시스템이 요청을 거부함(반환값 0)", "the system refused the request (return 0)", "系统拒绝了请求（返回值 0）", "系統拒絕了請求（回傳值 0）", "システムが要求を拒否しました（戻り値 0）", "ระบบปฏิเสธคำขอ (ค่าส่งกลับ 0)"},
            {"s_peak_one", "최고 주사율 특수값 1 전략 (peak/min = 1)", "Top-rate special value 1 (peak/min = 1)", "最高刷新率特殊值 1 策略（peak/min = 1）", "最高刷新率特殊值 1 策略（peak/min = 1）", "最高レート特殊値 1 戦略（peak/min = 1）", "กลยุทธ์ค่าพิเศษ 1 สำหรับรีเฟรชเรตสูงสุด (peak/min = 1)"},
            {"s_peak_one_about", "ColorOS 16/17 일부 기종에서 peak_refresh_rate=1, min_refresh_rate=1이 최고 주사율 고정 특수값으로 동작합니다(해외 검증). 다만 ColorOS 17의 SettingsObserver가 peak를 120.00001로, min이 60을 넘으면 0으로 되돌릴 수 있어 효과가 없을 수 있습니다. 켜기 전 원래값을 백업하고, 켠 뒤 실제 활성 모드로 확인하세요. 끄면 원래값으로 복원합니다.", "On some ColorOS 16/17 models peak_refresh_rate=1 and min_refresh_rate=1 act as the special value for the top refresh rate (reported abroad). ColorOS 17's SettingsObserver may still reset peak to 120.00001 and min above 60 to 0, so it may have no effect. The original values are saved before turning it on, and the actual active mode is read afterwards. Turning it off restores them.", "在部分 ColorOS 16/17 机型上，peak_refresh_rate=1、min_refresh_rate=1 可作为最高刷新率固定的特殊值（海外验证）。但 ColorOS 17 的 SettingsObserver 可能把 peak 改回 120.00001、把高于 60 的 min 重置为 0，因此可能无效。开启前会备份原值，开启后用实际活动模式确认；关闭时恢复原值。", "在部分 ColorOS 16/17 機型上，peak_refresh_rate=1、min_refresh_rate=1 可作為最高刷新率固定的特殊值（海外驗證）。但 ColorOS 17 的 SettingsObserver 可能把 peak 改回 120.00001、把高於 60 的 min 重設為 0，因此可能無效。開啟前會備份原值，開啟後以實際啟用模式確認；關閉時還原原值。", "ColorOS 16/17 の一部機種では peak_refresh_rate=1、min_refresh_rate=1 が最高リフレッシュレート固定の特殊値として働きます（海外で検証）。ただし ColorOS 17 の SettingsObserver が peak を 120.00001 に、min が 60 を超えると 0 に戻すことがあり、効果がない場合もあります。オンにする前に元の値を保存し、オンにした後に実際の有効モードで確認してください。オフにすると元の値に戻します。", "ใน ColorOS 16/17 บางรุ่น peak_refresh_rate=1 และ min_refresh_rate=1 ทำงานเป็นค่าพิเศษสำหรับล็อกรีเฟรชเรตสูงสุด (ทดสอบจากต่างประเทศ) แต่ SettingsObserver ของ ColorOS 17 อาจตั้ง peak กลับเป็น 120.00001 และ min ที่เกิน 60 กลับเป็น 0 จึงอาจไม่มีผล ระบบจะสำรองค่าเดิมก่อนเปิด และอ่านโหมดใช้งานจริงหลังเปิด ปิดแล้วจะคืนค่าเดิม"},
            {"s_restore_values", "원래값 복원", "Restore original values", "恢复原值", "還原原值", "元の値に戻す", "คืนค่าเดิม"},
            {"s_values_read", "현재값: ", "Current: ", "当前值：", "目前值：", "現在値: ", "ค่าปัจจุบัน: "},
            {"s_values_applied", "적용했습니다.", "Applied.", "已应用。", "已套用。", "適用しました。", "ใช้แล้ว"},
            {"s_values_restored", "원래값으로 되돌렸습니다.", "Original values restored.", "已恢复到原值。", "已還原為原值。", "元の値に戻しました。", "คืนค่าเดิมแล้ว"},
            {"s_values_noorig", "저장된 원래값이 없습니다. 먼저 '현재값 읽기'를 누르세요.", "No saved originals. Press 'Read current values' first.", "没有已保存的原值，请先点“读取当前值”。", "沒有已儲存的原值，請先點「讀取目前值」。", "保存された元の値がありません。先に「現在値を読む」を押してください。", "ยังไม่มีค่าเดิมที่บันทึกไว้ กด 'อ่านค่าปัจจุบัน' ก่อน"},
            {"s_invalid_value", "값이 올바르지 않습니다: ", "Invalid value: ", "值无效：", "值無效：", "値が正しくありません: ", "ค่าไม่ถูกต้อง: "},
            {"s_not_number", "숫자를 입력하세요.", "Enter a number.", "请输入数字。", "請輸入數字。", "数字を入力してください。", "กรุณากรอกตัวเลข"},

            {"s_preset_reapply", "저장한 앱 프리셋 다시 적용 (%1$d개)", "Reapply saved app presets (%1$d)", "重新应用已保存的应用预设（%1$d 个）", "重新套用已儲存的應用預設（%1$d 個）", "保存したアプリプリセットを再適用（%1$d 件）", "ใช้พรีเซ็ตแอปที่บันทึกไว้อีกครั้ง (%1$d รายการ)"},
            {"s_preset_empty", "저장된 앱 프리셋이 없습니다. 아래 '앱별 주사율 지정'에서 앱에 주사율을 적용하면 여기에 저장되고, 재부팅 후 이 버튼으로 한 번에 다시 적용할 수 있습니다.", "No saved app presets yet. Apply a rate to an app under 'Per-app refresh rate' below and it is saved here; after a reboot this button re-applies them all in one tap.", "还没有已保存的应用预设。在下方“按应用指定刷新率”中为应用应用刷新率后就会保存在这里，重启后可用此按钮一键重新应用。", "還沒有已儲存的應用預設。在下方「依應用程式指定刷新率」中為應用程式套用刷新率後就會儲存在這裡，重開機後可用此按鈕一鍵重新套用。", "保存されたアプリプリセットはありません。下の「アプリ別リフレッシュレート」でアプリにレートを適用するとここに保存され、再起動後はこのボタンでまとめて再適用できます。", "ยังไม่มีพรีเซ็ตแอปที่บันทึกไว้ เมื่อกำหนดรีเฟรชเรตให้แอปในหัวข้อ 'กำหนดรีเฟรชเรตตามแอป' ด้านล่าง ค่าจะถูกบันทึกที่นี่ และหลังรีบูตสามารถใช้ปุ่มนี้เพื่อนำไปใช้ทั้งหมดในครั้งเดียว"},
            {"s_preset_saved", "저장된 앱 프리셋 %1$d개 · 재부팅 후 이 버튼으로 한 번에 다시 적용", "%1$d saved app presets · one tap here re-applies them after a reboot", "已保存 %1$d 个应用预设 · 重启后可在此一键重新应用", "已儲存 %1$d 個應用預設 · 重開機後可在此一鍵重新套用", "保存済みアプリプリセット %1$d 件 · 再起動後はこのボタンでまとめて再適用", "บันทึกพรีเซ็ตแอปไว้ %1$d รายการ · หลังรีบูตแตะที่นี่เพื่อนำไปใช้ทั้งหมดอีกครั้ง"},
            {"s_preset_vote_q", "전역 120Hz 투표가 켜져 있습니다", "The global 120 Hz vote is on", "全局 120Hz 投票已开启", "全域 120Hz 投票已開啟", "全体 120Hz 投票がオンです", "โหวต 120Hz ทั้งระบบเปิดอยู่"},
            {"s_preset_none", "저장된 앱 프리셋이 없습니다.", "No saved app presets.", "没有已保存的应用预设。", "沒有已儲存的應用預設。", "保存されたアプリプリセットがありません。", "ไม่มีพรีเซ็ตแอปที่บันทึกไว้"},
            {"s_preset_reapplied", "프리셋 재적용: %1$d개 중 성공 %2$d · 거부 %3$d · 확인 불가 %4$d · 실패 %5$d", "Presets re-applied: %2$d accepted, %3$d refused, %4$d unreadable, %5$d failed of %1$d", "重新应用预设：共 %1$d 个，成功 %2$d · 拒绝 %3$d · 无法确认 %4$d · 失败 %5$d", "重新套用預設：共 %1$d 個，成功 %2$d · 拒絕 %3$d · 無法確認 %4$d · 失敗 %5$d", "プリセット再適用: %1$d 件中 成功 %2$d・拒否 %3$d・確認不可 %4$d・失敗 %5$d", "ใช้พรีเซ็ตซ้ำ: สำเร็จ %2$d · ปฏิเสธ %3$d · ตรวจไม่ได้ %4$d · ล้มเหลว %5$d จาก %1$d"},
            {"s_preset_restored", "앱 프리셋 %1$d개를 저장했습니다. 상단 버튼으로 다시 적용하세요.", "Saved %1$d app presets. Use the top button to re-apply them.", "已保存 %1$d 个应用预设。请用顶部按钮重新应用。", "已儲存 %1$d 個應用預設。請用頂部按鈕重新套用。", "アプリプリセット %1$d 件を保存しました。上部のボタンで再適用してください。", "บันทึกพรีเซ็ตแอปไว้ %1$d รายการ ใช้ปุ่มด้านบนเพื่อนำไปใช้ซ้ำ"},

            {"s_app_fold", "앱별 주사율 지정 (비루팅)", "Per-app refresh rate (no root)", "按应用指定刷新率（免 root）", "依應用程式指定刷新率（免 root）", "アプリ別リフレッシュレート（非 root）", "กำหนดรีเฟรชเรตตามแอป (ไม่รูท)"},
            {"s_app_how", "ColorOS 17의 oplusscreenmode 서비스 트랜잭션 12(requestGameRefreshRate)로 앱마다 주사율을 지정합니다. rateId는 1=90Hz, 2=60Hz, 3=120Hz, 4=144Hz, 7=165Hz(순서 주의)이고 0을 보내면 해제입니다. adb 셸 권한(보간 도우미)으로 루트 없이 실행합니다. 이 지정은 시스템 메모리 상태라 재부팅하면 초기화되고, 기기·빌드에 따라 트랜잭션 번호가 다를 수 있습니다. 144Hz·165Hz는 패널이 지원할 때만 의미가 있으며 OPD2515(최대 120Hz)에서는 제한될 수 있습니다. 서비스 반환값으로 시스템이 요청을 받아들였는지도 함께 표시합니다.", "Sets a refresh rate per app through ColorOS 17's oplusscreenmode transaction 12 (requestGameRefreshRate). rateIds are 1=90 Hz, 2=60 Hz, 3=120 Hz, 4=144 Hz, 7=165 Hz (not in Hz order); 0 releases the app. It runs through the helper's adb shell rights without root. The setting lives in system memory and is cleared by a reboot, and the transaction number can differ between models and builds. 144/165 Hz only matter on panels that support them; on OPD2515 (120 Hz max) they may be capped. The boolean the service returns is shown as well.", "通过 ColorOS 17 的 oplusscreenmode 事务 12（requestGameRefreshRate）为每个应用指定刷新率。rateId 为 1=90Hz、2=60Hz、3=120Hz、4=144Hz、7=165Hz（注意顺序），发送 0 即解除。通过插帧助手的 adb shell 权限免 root 执行。该设置保存在系统内存中，重启后清除，事务编号也可能因机型和版本而异。144/165Hz 仅在面板支持时有意义，OPD2515（最高 120Hz）上可能被限制。同时显示服务返回的布尔值以表示系统是否接受请求。", "透過 ColorOS 17 的 oplusscreenmode 交易 12（requestGameRefreshRate）為每個應用程式指定刷新率。rateId 為 1=90Hz、2=60Hz、3=120Hz、4=144Hz、7=165Hz（注意順序），傳送 0 即解除。透過補幀助手的 adb shell 權限免 root 執行。此設定存在系統記憶體中，重開機後清除，交易編號也可能因機型與版本而異。144/165Hz 僅在面板支援時有意義，OPD2515（最高 120Hz）上可能受限。同時顯示服務回傳的布林值以表示系統是否接受請求。", "ColorOS 17 の oplusscreenmode トランザクション 12（requestGameRefreshRate）でアプリごとのリフレッシュレートを指定します。rateId は 1=90Hz、2=60Hz、3=120Hz、4=144Hz、7=165Hz（順序に注意）で、0 を送ると解除です。補間ヘルパーの adb シェル権限で非 root でも実行します。この指定はシステムのメモリ状態なので再起動で初期化され、トランザクション番号は機種・ビルドで異なる場合があります。144/165Hz はパネルが対応する場合のみ意味があり、OPD2515（最大 120Hz）では制限されることがあります。サービスが返すブール値で要求が受理されたかも併せて表示します。", "กำหนดรีเฟรชเรตตามแอปผ่าน oplusscreenmode ทรานแซกชัน 12 (requestGameRefreshRate) ของ ColorOS 17 rateId คือ 1=90Hz, 2=60Hz, 3=120Hz, 4=144Hz, 7=165Hz (ระวังลำดับ) และส่ง 0 เพื่อยกเลิก ทำงานผ่านสิทธิ์ adb shell ของตัวช่วยแทรกเฟรมโดยไม่ต้องรูท ค่านี้อยู่ในหน่วยความจำระบบจะรีเซ็ตเมื่อรีบูต และเลขทรานแซกชันอาจต่างกันตามรุ่นและบิลด์ 144/165Hz มีความหมายเมื่อแผงรองรับเท่านั้น บน OPD2515 (สูงสุด 120Hz) อาจถูกจำกัด และจะแสดงค่าบูลีนที่บริการส่งกลับด้วยว่าระบบรับคำขอหรือไม่"},
            {"s_app_list", "보간 대상 앱 (홈에서 고른 게임)", "Interpolation target apps (games chosen on Home)", "插帧目标应用（主页中选择的游戏）", "補幀目標應用程式（首頁中選擇的遊戲）", "補間対象アプリ（ホームで選んだゲーム）", "แอปเป้าหมายการแทรกเฟรม (เกมที่เลือกในหน้าหลัก)"},
            {"s_app_none", "고른 게임이 없습니다. 홈의 '게임 고르기'에서 고르거나 아래에 패키지명을 직접 입력하세요.", "No games chosen yet. Choose them under 'Choose games' on Home, or type a package name below.", "尚未选择游戏。请在主页的“选择游戏”中选择，或在下方直接输入包名。", "尚未選擇遊戲。請在首頁的「選擇遊戲」中選擇，或在下方直接輸入套件名稱。", "ゲームがまだ選ばれていません。ホームの「ゲームを選ぶ」で選ぶか、下にパッケージ名を直接入力してください。", "ยังไม่ได้เลือกเกม เลือกได้ที่ 'เลือกเกม' ในหน้าหลัก หรือพิมพ์ชื่อแพ็กเกจด้านล่าง"},
            {"s_app_input", "패키지명 직접 입력 (예: com.example.game)", "Type a package name (e.g. com.example.game)", "直接输入包名（例如 com.example.game）", "直接輸入套件名稱（例如 com.example.game）", "パッケージ名を直接入力（例: com.example.game）", "พิมพ์ชื่อแพ็กเกจเอง (เช่น com.example.game)"},
            {"s_app_rate", "적용할 주사율", "Refresh rate to apply", "要应用的刷新率", "要套用的刷新率", "適用するリフレッシュレート", "รีเฟรชเรตที่จะใช้"},
            {"s_app_rate_120", "120Hz", "120Hz", "120Hz", "120Hz", "120Hz", "120Hz"},
            {"s_app_rate_144", "144Hz", "144Hz", "144Hz", "144Hz", "144Hz", "144Hz"},
            {"s_app_rate_90", "90Hz", "90Hz", "90Hz", "90Hz", "90Hz", "90Hz"},
            {"s_app_rate_off", "기본(해제)", "Default (release)", "默认（解除）", "預設（解除）", "既定（解除）", "ค่าเริ่มต้น (ยกเลิก)"},
            {"s_app_apply", "선택 앱에 적용", "Apply to chosen apps", "应用到所选应用", "套用到所選應用程式", "選んだアプリに適用", "ใช้กับแอปที่เลือก"},
            {"s_app_clear", "선택 앱 일괄 해제", "Release chosen apps", "批量解除所选应用", "批次解除所選應用程式", "選んだアプリを一括解除", "ยกเลิกแอปที่เลือกทั้งหมด"},
            {"s_app_applied", "%1$d개 앱에 %2$s 요청을 보냈습니다.", "Sent %2$s requests for %1$d apps.", "已为 %1$d 个应用发送 %2$s 请求。", "已為 %1$d 個應用程式傳送 %2$s 請求。", "%1$d 個のアプリに %2$s の要求を送りました。", "ส่งคำขอ %2$s ให้ %1$d แอปแล้ว"},
            {"s_app_cleared", "%1$d개 앱의 지정을 해제했습니다.", "Released the rate for %1$d apps.", "已解除 %1$d 个应用的指定。", "已解除 %1$d 個應用程式的指定。", "%1$d 個のアプリの指定を解除しました。", "ยกเลิกการกำหนดของ %1$d แอปแล้ว"},
            {"s_app_no_target", "적용할 앱을 체크하거나 패키지명을 입력하세요.", "Tick an app or type a package name.", "请勾选应用或输入包名。", "請勾選應用程式或輸入套件名稱。", "アプリをチェックするかパッケージ名を入力してください。", "ติ๊กเลือกแอปหรือพิมพ์ชื่อแพ็กเกจ"},
            {"s_invalid_package", "패키지명이 올바르지 않습니다 (예: com.example.game): ", "Invalid package name (e.g. com.example.game): ", "包名无效（例如 com.example.game）：", "套件名稱無效（例如 com.example.game）：", "パッケージ名が正しくありません（例: com.example.game）: ", "ชื่อแพ็กเกจไม่ถูกต้อง (เช่น com.example.game): "},
            {"s_app_rate_sent", "%1$s → %2$s 요청을 보냈습니다.", "Sent %2$s request for %1$s.", "已为 %1$s 发送 %2$s 请求。", "已為 %1$s 傳送 %2$s 請求。", "%1$s に %2$s の要求を送りました。", "ส่งคำขอ %2$s ให้ %1$s แล้ว"},
            {"s_app_rate_bad", "앱별 주사율 요청 실패: ", "Per-app rate request failed: ", "按应用刷新率请求失败：", "依應用程式刷新率請求失敗：", "アプリ別リフレッシュレート要求に失敗: ", "คำขอรีเฟรชเรตตามแอปล้มเหลว: "},
            {"s_app_assigned", "저장된 프리셋: %1$s (재부팅 시 시스템에서 초기화)", "Saved preset: %1$s (system clears it on reboot)", "已保存预设：%1$s（重启后系统清除）", "已儲存預設：%1$s（重開機後系統清除）", "保存済みプリセット: %1$s（再起動でシステムが初期化）", "พรีเซ็ตที่บันทึก: %1$s (ระบบรีเซ็ตเมื่อรีบูต)"},
            {"s_game_fold", "게임 어시스턴트 화이트리스트 안내", "Game Assistant whitelist guide", "游戏助手白名单说明", "遊戲助手白名單說明", "ゲームアシスタントのホワイトリスト案内", "คู่มือไวต์ลิสต์เกมแอสซิสแทนต์"},
            {"s_game_how", "ColorOS 게임 어시스턴트(com.oplus.games)에 게임을 추가하고 게임별 주사율·성능 모드를 최고로 두면 터치 없이 60Hz로 내려가는 현상을 줄일 수 있다는 커뮤니티 제보가 있습니다. 공식 문서나 OPD2515 실기기로 검증된 방법은 아니며, 게임에 따라 더 버벅이거나 발열이 늘 수 있습니다.", "Community reports say adding the game to ColorOS Game Assistant (com.oplus.games) and setting its per-game refresh rate / performance mode to the highest can reduce drops to 60 Hz without touch. This is not verified by official docs or on a real OPD2515; it may make some games stutter more or run hotter.", "社区反馈称，把游戏加入 ColorOS 游戏助手（com.oplus.games）并将游戏专属刷新率/性能模式调到最高，可以减少无触摸时掉到 60Hz 的现象。此说法未经官方文档或 OPD2515 真机验证，部分游戏可能更卡或更热。", "社群回報稱，把遊戲加入 ColorOS 遊戲助手（com.oplus.games）並將遊戲專屬刷新率／效能模式調到最高，可減少無觸控時掉到 60Hz 的現象。此說法未經官方文件或 OPD2515 實機驗證，部分遊戲可能更卡或更熱。", "ColorOS のゲームアシスタント（com.oplus.games）にゲームを追加し、ゲームごとのリフレッシュレート／性能モードを最大にすると、タッチ無しで 60Hz に落ちる現象が減るというコミュニティ報告があります。公式文書や OPD2515 実機での検証はなく、ゲームによっては重くなったり熱くなったりします。", "มีรายงานจากชุมชนว่าการเพิ่มเกมในเกมแอสซิสแทนต์ของ ColorOS (com.oplus.games) และตั้งรีเฟรชเรต/โหมดประสิทธิภาพของเกมให้สูงสุดช่วยลดการหล่นเป็น 60Hz โดยไม่แตะจอได้ ยังไม่ได้รับการยืนยันจากเอกสารทางการหรือเครื่อง OPD2515 จริง บางเกมอาจกระตุกหรือร้อนขึ้น"},
            {"s_game_open", "게임 어시스턴트 열기", "Open Game Assistant", "打开游戏助手", "開啟遊戲助手", "ゲームアシスタントを開く", "เปิดเกมแอสซิสแทนต์"},
            {"s_game_none", "게임 어시스턴트 앱을 찾지 못했습니다. 설정 > 앱에서 '게임'을 검색해 여세요.", "Game Assistant was not found. Search for 'Games' under Settings > Apps.", "未找到游戏助手。请在“设置 > 应用”中搜索“游戏”。", "找不到遊戲助手。請在「設定 > 應用程式」中搜尋「遊戲」。", "ゲームアシスタントが見つかりません。設定 > アプリで「ゲーム」を検索してください。", "ไม่พบแอปเกมแอสซิสแทนต์ ค้นหา 'เกม' ใน การตั้งค่า > แอป"},

            {"s_diag_fold", "진단 · 로그", "Diagnostics & log", "诊断与日志", "診斷與日誌", "診断・ログ", "การวินิจฉัยและบันทึก"},
            {"s_diag_copy", "진단 요약 복사 (민감정보 마스킹)", "Copy diagnostics summary (sensitive data masked)", "复制诊断摘要（敏感信息已遮盖）", "複製診斷摘要（敏感資訊已遮蓋）", "診断要約をコピー（機密情報はマスク）", "คัดลอกสรุปการวินิจฉัย (ปิดข้อมูลอ่อนไหว)"},
            {"s_diag_copied", "진단 요약을 복사했습니다.", "Diagnostics summary copied.", "已复制诊断摘要。", "已複製診斷摘要。", "診断要約をコピーしました。", "คัดลอกสรุปการวินิจฉัยแล้ว"},
            {"s_diag_none", "아직 진단 결과가 없습니다. '진단 새로 읽기'를 누르세요.", "No diagnostics yet. Press 'Read diagnostics again'.", "尚无诊断结果，请点“重新读取诊断”。", "尚無診斷結果，請點「重新讀取診斷」。", "診断結果がまだありません。「診断を読み直す」を押してください。", "ยังไม่มีการวินิจฉัย กด 'อ่านการวินิจฉัยใหม่'"},
            {"s_diag_about", "시리얼·MAC·IP·와이파이 이름·이메일·토큰·긴 16진수는 자동으로 가립니다. 실기기 검증 전임을 함께 기록합니다.", "Serials, MACs, IP addresses, Wi-Fi names, e-mails, tokens and long hex strings are masked automatically. The report also states that real-device verification is pending.", "序列号、MAC、IP、Wi-Fi 名称、邮箱、令牌和长十六进制串会自动遮盖，并注明尚未真机验证。", "序號、MAC、IP、Wi-Fi 名稱、電子郵件、權杖與長十六進位字串會自動遮蓋，並註明尚未實機驗證。", "シリアル・MAC・IP・Wi-Fi 名・メール・トークン・長い 16 進数は自動で伏せます。実機未検証であることも併せて記録します。", "ซีเรียล MAC IP ชื่อ Wi-Fi อีเมล โทเคน และเลขฐานสิบหกยาวจะถูกปิดอัตโนมัติ และระบุว่ายังไม่ทดสอบบนเครื่องจริง"},

            {"s_cmd_fold", "확인 · 복구 명령 (CMD / PowerShell / Shell)", "Check & restore commands (CMD / PowerShell / Shell)", "检查与恢复命令（CMD / PowerShell / Shell）", "檢查與還原命令（CMD / PowerShell / Shell）", "確認・復元コマンド（CMD / PowerShell / Shell）", "คำสั่งตรวจและคืนค่า (CMD / PowerShell / Shell)"},
            {"s_cmd_about", "PC의 adb로 같은 확인·복구를 직접 할 수 있습니다. Windows CMD는 findstr와 큰따옴표를 안전하게 쓴 명령입니다.", "Run the same checks and restore from a PC with adb. The Windows CMD page uses findstr with safe double quotes.", "可用 PC 的 adb 直接做同样的检查与恢复。Windows CMD 页使用 findstr 并安全加引号。", "可用 PC 的 adb 直接做同樣的檢查與還原。Windows CMD 頁使用 findstr 並安全加上引號。", "PC の adb で同じ確認・復元を直接行えます。Windows CMD は findstr と安全な二重引用符で書いています。", "ตรวจและคืนค่าแบบเดียวกันได้จาก adb บน PC หน้า Windows CMD ใช้ findstr และเครื่องหมายคำพูดอย่างปลอดภัย"},
            {"s_cmd_copy", "이 명령 복사", "Copy these commands", "复制这些命令", "複製這些命令", "このコマンドをコピー", "คัดลอกคำสั่งนี้"},
            {"s_cmd_copied", "명령을 복사했습니다.", "Commands copied.", "已复制命令。", "已複製命令。", "コマンドをコピーしました。", "คัดลอกคำสั่งแล้ว"},
            {"s_cmd_tab_cmd", "Windows CMD", "Windows CMD", "Windows CMD", "Windows CMD", "Windows CMD", "Windows CMD"},
            {"s_cmd_tab_ps", "PowerShell", "PowerShell", "PowerShell", "PowerShell", "PowerShell", "PowerShell"},
            {"s_cmd_tab_sh", "Shell", "Shell", "Shell", "Shell", "Shell", "Shell"},

            {"s_backup_fold", "설정 백업 / 복원 (JSON)", "Settings backup / restore (JSON)", "设置备份/恢复（JSON）", "設定備份／還原（JSON）", "設定のバックアップ／復元（JSON）", "สำรอง/คืนค่าการตั้งค่า (JSON)"},
            {"s_backup_about", "테마·언어·업데이트 팝업·자동 재투표·쿨다운·주사율 설정값을 JSON으로 보관합니다. 잘못된 값·제어문자·범위 초과·알 수 없는 필드는 통째로 거부합니다.", "Keeps theme, language, update popup, automatic re-vote, cooldown and refresh-rate settings as JSON. Wrong values, control characters, out-of-range numbers and unknown fields are refused whole.", "以 JSON 保存主题、语言、更新弹窗、自动重投、冷却与刷新率设置。错误值、控制字符、超范围数值和未知字段会整体拒绝。", "以 JSON 儲存主題、語言、更新彈窗、自動重投、冷卻與刷新率設定。錯誤值、控制字元、超範圍數值與未知欄位會整批拒絕。", "テーマ・言語・更新ポップアップ・自動再投票・クールダウン・リフレッシュレート設定を JSON で保存します。誤った値・制御文字・範囲外・不明な項目は全体を拒否します。", "เก็บธีม ภาษา ป๊อปอัปอัปเดต โหวตซ้ำอัตโนมัติ คูลดาวน์ และการตั้งค่ารีเฟรชเรตเป็น JSON ค่าผิด อักขระควบคุม ค่าเกินช่วง และฟิลด์ที่ไม่รู้จักจะถูกปฏิเสธทั้งหมด"},
            {"s_backup_copy", "백업 JSON 복사", "Copy backup JSON", "复制备份 JSON", "複製備份 JSON", "バックアップ JSON をコピー", "คัดลอก JSON สำรอง"},
            {"s_backup_copied", "백업 JSON을 복사했습니다.", "Backup JSON copied.", "已复制备份 JSON。", "已複製備份 JSON。", "バックアップ JSON をコピーしました。", "คัดลอก JSON สำรองแล้ว"},
            {"s_backup_paste", "붙여넣은 JSON 복원", "Restore pasted JSON", "恢复粘贴的 JSON", "還原貼上的 JSON", "貼り付けた JSON を復元", "คืนค่า JSON ที่วาง"},
            {"s_backup_hint", "백업 JSON을 붙여넣으세요", "Paste the backup JSON", "粘贴备份 JSON", "貼上備份 JSON", "バックアップ JSON を貼り付けてください", "วาง JSON สำรองที่นี่"},
            {"s_backup_ok", "설정을 복원했습니다.", "Settings restored.", "已恢复设置。", "已還原設定。", "設定を復元しました。", "คืนค่าการตั้งค่าแล้ว"},
            {"s_backup_bad", "복원할 수 없습니다: ", "Cannot restore: ", "无法恢复：", "無法還原：", "復元できません: ", "คืนค่าไม่ได้: "},

            {"s_look_fold", "테마 · 언어 · 업데이트", "Theme · language · updates", "主题·语言·更新", "主題·語言·更新", "テーマ・言語・更新", "ธีม ภาษา การอัปเดต"},
            {"s_theme", "테마 (순수 화이트 / 블랙)", "Theme (pure white / black)", "主题（纯白/黑）", "主題（純白／黑）", "テーマ（純白／黒）", "ธีม (ขาว/ดำล้วน)"},
            {"s_theme_system", "시스템 자동", "Follow system", "跟随系统", "跟隨系統", "システムに従う", "ตามระบบ"},
            {"s_theme_light", "라이트 #FFFFFF", "Light #FFFFFF", "浅色 #FFFFFF", "淺色 #FFFFFF", "ライト #FFFFFF", "สว่าง #FFFFFF"},
            {"s_theme_dark", "다크 #000000", "Dark #000000", "深色 #000000", "深色 #000000", "ダーク #000000", "มืด #000000"},
            {"s_language", "언어", "Language", "语言", "語言", "言語", "ภาษา"},
            {"s_lang_system", "시스템 언어", "System language", "系统语言", "系統語言", "システム言語", "ภาษาระบบ"},
            {"s_update_popup", "실행 시 새 버전 팝업", "New-version popup on launch", "启动时新版本弹窗", "啟動時新版本彈窗", "起動時の新バージョンポップアップ", "ป๊อปอัปเวอร์ชันใหม่ตอนเปิดแอป"},
            {"s_update_popup_about", "앱을 열 때 GitHub Releases(WaraGe/SmoothOS)를 확인하고 새 버전이 있으면 알려줍니다. 끄면 업데이트 확인 버튼을 누를 때만 확인합니다.", "When the app opens it checks GitHub Releases (WaraGe/SmoothOS) and mentions a newer version. When off, it checks only when you press the update button.", "打开应用时检查 GitHub Releases（WaraGe/SmoothOS）并提示新版本。关闭后仅在点更新按钮时检查。", "開啟應用程式時檢查 GitHub Releases（WaraGe/SmoothOS）並提示新版本。關閉後僅在點更新按鈕時檢查。", "アプリを開くと GitHub Releases（WaraGe/SmoothOS）を確認し、新しければ知らせます。オフなら更新ボタンを押したときだけ確認します。", "เมื่อเปิดแอปจะตรวจ GitHub Releases (WaraGe/SmoothOS) และแจ้งถ้ามีเวอร์ชันใหม่ หากปิดจะตรวจเมื่อกดปุ่มอัปเดตเท่านั้น"},
            {"s_update_check", "업데이트 확인", "Check for updates", "检查更新", "檢查更新", "更新を確認", "ตรวจอัปเดต"},
            {"s_update_downloading", "받는 중 %1$d%% (시도 %2$d)", "Downloading %1$d%% (try %2$d)", "下载中 %1$d%%（第 %2$d 次）", "下載中 %1$d%%（第 %2$d 次）", "ダウンロード中 %1$d%%（試行 %2$d）", "กำลังดาวน์โหลด %1$d%% (ครั้งที่ %2$d)"},
            {"s_update_new", "새 버전 %1$s이 있습니다.", "New version %1$s is available.", "有新版本 %1$s。", "有新版本 %1$s。", "新しいバージョン %1$s があります。", "มีเวอร์ชันใหม่ %1$s"},
            {"s_update_latest", "최신 버전입니다 (%1$s).", "Up to date (%1$s).", "已是最新版本（%1$s）。", "已是最新版本（%1$s）。", "最新です（%1$s）。", "เป็นเวอร์ชันล่าสุด (%1$s)"},
            {"s_update_offline", "확인하지 못했습니다: ", "Could not check: ", "无法检查：", "無法檢查：", "確認できませんでした: ", "ตรวจไม่ได้: "},
            {"s_update_q", "새 버전으로 업데이트할까요?", "Update to the new version?", "要更新到新版本吗？", "要更新到新版本嗎？", "新しいバージョンに更新しますか？", "อัปเดตเป็นเวอร์ชันใหม่หรือไม่"},
            {"s_update_now", "받아서 설치", "Download & install", "下载并安装", "下載並安裝", "ダウンロードしてインストール", "ดาวน์โหลดและติดตั้ง"},
            {"s_update_later", "나중에", "Later", "以后再说", "稍後", "後で", "ภายหลัง"},

            {"s_credit_fold", "출처 · 라이선스", "Credits & license", "出处与许可证", "出處與授權", "出典・ライセンス", "ที่มาและสัญญาอนุญาต"},
            {"s_credit_text", "SmoothOS v0.0.5는 qoqoqi/android-frame-interpolation v0.25(엔진 2)를 기반으로 한 수정판입니다. 원본은 GPL-3.0-or-later이며, 출처를 표시하면 소스 공개 없이 쓸 수 있는 예외(LICENSE-EXCEPTION.md)가 있습니다. 보증은 없습니다.\\n\\nSmoothOS의 수정: 패키지명 dev.warage.smoothos, ColorOS 17 TouchIdle 해제(임시 루팅·nsenter bind-mount·소프트 리부팅), 비루팅 주사율 방어, 비루팅 앱별 주사율 지정(oplusscreenmode 12), 실제 활성 모드 검증(cmd display get-active-mode 0), 최고 주사율 특수값 1 전략, 6개 언어, 순수 화이트/블랙 테마, 접이식 설정, WaraGe/SmoothOS 자동 업데이트, 설정 백업/복원, 진단 마스킹, 명령 도우미,  새 아이콘. v0.0.3: 빠른 설정 120Hz 투표 타일(SmoothOsTileService), 기기 지원 주사율 자동 감지와 미지원 칩 비활성 표시, dumpsys display 진단, 글꼴 배율 상한(팝업 1.25×·버튼/칩 1.2×), 순수 단색 고정 높이 스크롤 다이얼로그, 마스킹·파서 엄격화. v0.0.4: 앱별 주사율 프리셋 영속 저장·120Hz 페이지 상단 원탭 재적용(앱별 성공/거부 요약, 전역 투표 경고), 백업 JSON에 앱 프리셋 선택 필드(패키지 allowlist·rateId·최대 128개), SurfaceFlinger timestats 표시 주사율 진단, 업데이트 확인 5초 재시도·실패 이유 진단 기록·리다이렉트 allowlist·.part/.prev 정리, ReDoS 선형화(따옴표 비밀값 정규식·serviceResult), 순수 단색 팔레트 정리. v0.0.5: 120Hz 페이지에 실제 표시 FPS 측정 UI(timestats 시작·결과 보기·끄기, 투표·활성 모드·실제 표시 FPS 3자 대조와 정직한 판정), 홈 화면 앱 바로가기 3종(120Hz 페이지·앱 프리셋 재적용·진단 요약 복사), 새 권한 없이 앱 실행 시 부팅 ID 비교로 띄우는 재부팅 후 프리셋 재적용 배너(기본 OFF), 폴백 60Hz 정규화·timestats 소수 경계·링크 해제 누수·브로커 stderr 교착·바쁨 잠금 경합 등 심층 감사 수정.", "SmoothOS v0.0.5 is a modified edition based on qoqoqi/android-frame-interpolation v0.25 (engine 2). The original is GPL-3.0-or-later with an exception (LICENSE-EXCEPTION.md) that lets it be used without publishing the source if attribution is given. No warranty.\\n\\nSmoothOS changes: package dev.warage.smoothos, ColorOS 17 TouchIdle unlock (temporary root, nsenter bind-mount, soft reboot), no-root refresh-rate defence, no-root per-app refresh rate (oplusscreenmode 12), actual active mode check (cmd display get-active-mode 0), top-rate special value 1 strategy, six languages, pure white/black theme, accordion settings, WaraGe/SmoothOS auto-update, settings backup/restore, masked diagnostics, command helper,  new icon. v0.0.3: Quick Settings 120 Hz vote tile (SmoothOsTileService), auto-detected supported refresh rates with unsupported chips disabled, dumpsys display diagnostics, font-scale caps (popups 1.25×, buttons/chips 1.2×), solid-colour height-capped scrolling dialogs, stricter masking and parsers. v0.0.4: persistent per-app refresh-rate presets with one-tap re-apply at the top of the 120Hz page (per-app accepted/refused summary, global vote warning), optional app-preset field in backup JSON (package allowlist, rate id, max 128), SurfaceFlinger timestats displayed rate in diagnostics, update check 5 s retry and failure reason in diagnostics, redirect allowlist and .part/.prev cleanup, linear-time ReDoS fixes (quoted-secret regex, serviceResult), monochrome palette cleanup. v0.0.5: real displayed-FPS measurement UI on the 120Hz page (timestats start/read/stop, vote vs active mode vs displayed fps compared with an honest verdict), three launcher app shortcuts (120Hz page, re-apply app presets, copy diagnostics), an in-app post-reboot re-apply banner gated on a boot-id comparison with no new permission (default OFF), and deep-audit fixes (60 Hz floor normalisation, timestats decimal boundary, redirect disconnect leak, broker stderr deadlock, busy-lock races).", "SmoothOS v0.0.5 基于 qoqoqi/android-frame-interpolation v0.25（引擎 2）修改。原版为 GPL-3.0-or-later，并附有署名例外（LICENSE-EXCEPTION.md），注明出处即可不公开源码使用。无任何担保。\\n\\nSmoothOS 修改：包名 dev.warage.smoothos、ColorOS 17 TouchIdle 解锁（临时 root、nsenter bind-mount、软重启）、免 root 刷新率防护、免 root 按应用刷新率（oplusscreenmode 12）、实际活动模式验证（cmd display get-active-mode 0）、最高刷新率特殊值 1 策略、六种语言、纯白/黑主题、折叠式设置、WaraGe/SmoothOS 自动更新、设置备份/恢复、诊断遮盖、命令助手、 新图标。v0.0.3：快捷设置 120Hz 投票磁贴（SmoothOsTileService）、自动检测本机支持刷新率并禁用不支持的芯片、dumpsys display 诊断、字体缩放上限（弹窗 1.25×、按钮/芯片 1.2×）、纯色限高滚动对话框、遮盖与解析强化。 v0.0.4：按应用刷新率预设持久保存与 120Hz 页顶部一键重新应用（逐应用成功/拒绝摘要、全局投票警告），备份 JSON 增加可选的应用预设字段（包名 allowlist、rateId、最多 128 个），SurfaceFlinger timestats 实际显示刷新率诊断，更新检查 5 秒重试与失败原因诊断记录、重定向 allowlist 与 .part/.prev 清理，ReDoS 线性化（引号秘密值正则、serviceResult），纯黑白调色板整理。 v0.0.5：120Hz 页实际显示 FPS 测量界面（timestats 开始·查看结果·停止，投票·活动模式·实际显示 FPS 三方对照与诚实判定），三个桌面快捷方式（120Hz 页面·重新应用应用预设·复制诊断摘要），不新增权限、打开应用时以 boot id 比较显示的重启后预设重新应用横幅（默认关闭），以及深入审计修复（60Hz 下限归一化、timestats 小数边界、重定向断开泄漏、broker stderr 死锁、忙碌锁竞态）。", "SmoothOS v0.0.5 基於 qoqoqi/android-frame-interpolation v0.25（引擎 2）修改。原版為 GPL-3.0-or-later，並附有署名例外（LICENSE-EXCEPTION.md），註明出處即可不公開原始碼使用。無任何擔保。\\n\\nSmoothOS 修改：套件名稱 dev.warage.smoothos、ColorOS 17 TouchIdle 解鎖（臨時 root、nsenter bind-mount、軟重啟）、免 root 刷新率防護、免 root 依應用程式刷新率（oplusscreenmode 12）、實際啟用模式驗證（cmd display get-active-mode 0）、最高刷新率特殊值 1 策略、六種語言、純白／黑主題、摺疊式設定、WaraGe/SmoothOS 自動更新、設定備份／還原、診斷遮蓋、命令助手、 新圖示。v0.0.3：快捷設定 120Hz 投票磁貼（SmoothOsTileService）、自動偵測本機支援刷新率並停用不支援的晶片、dumpsys display 診斷、字型縮放上限（對話方塊 1.25×、按鈕／晶片 1.2×）、純色限高滾動對話方塊、遮蓋與解析強化。 v0.0.4：依應用程式刷新率預設持久儲存與 120Hz 頁頂部一鍵重新套用（逐應用成功/拒絕摘要、全域投票警告），備份 JSON 增加可選的應用預設欄位（套件 allowlist、rateId、最多 128 個），SurfaceFlinger timestats 實際顯示刷新率診斷，更新檢查 5 秒重試與失敗原因診斷記錄、重新導向 allowlist 與 .part/.prev 清理，ReDoS 線性化（引號秘密值正則、serviceResult），純黑白調色盤整理。 v0.0.5：120Hz 頁實際顯示 FPS 測量介面（timestats 開始·查看結果·停止，投票·啟用模式·實際顯示 FPS 三方對照與誠實判定），三個桌面捷徑（120Hz 頁面·重新套用應用預設·複製診斷摘要），不新增權限、開啟應用程式時以 boot id 比較顯示的重啟後預設重新套用橫幅（預設關閉），以及深入稽核修正（60Hz 下限正規化、timestats 小數邊界、重新導向斷開洩漏、broker stderr 死結、忙碌鎖競態）。", "SmoothOS v0.0.5 は qoqoqi/android-frame-interpolation v0.25（エンジン 2）を基にした改変版です。原本は GPL-3.0-or-later で、出典を明示すればソース公開なしで使える例外（LICENSE-EXCEPTION.md）があります。保証はありません。\\n\\nSmoothOS の改変: パッケージ dev.warage.smoothos、ColorOS 17 TouchIdle 解除（一時 root・nsenter bind-mount・ソフトリブート）、非 root リフレッシュレート防御、非 root アプリ別リフレッシュレート（oplusscreenmode 12）、実際の有効モード検証（cmd display get-active-mode 0）、最高レート特殊値 1 戦略、6 言語、純白／黒テーマ、折りたたみ設定、WaraGe/SmoothOS 自動更新、設定バックアップ／復元、診断マスク、コマンドヘルパー、 新アイコン。v0.0.3: クイック設定の 120Hz 投票タイル（SmoothOsTileService）、端末対応リフレッシュレートの自動検出と非対応チップの無効表示、dumpsys display 診断、文字サイズ上限（ダイアログ 1.25×・ボタン/チップ 1.2×）、純色・高さ上限付きスクロールダイアログ、マスク／パーサー強化。 v0.0.4: アプリ別リフレッシュレートのプリセット永続保存と 120Hz ページ上部のワンタップ再適用（アプリ別の成功/拒否要約、全体投票の警告）、バックアップ JSON にアプリプリセットの任意フィールド（パッケージ allowlist・rateId・最大 128 件）、SurfaceFlinger timestats の表示レート診断、更新確認の 5 秒再試行と失敗理由の診断記録・リダイレクト allowlist・.part/.prev の整理、ReDoS の線形化（引用符付き秘密値の正規表現・serviceResult）、純白/黒パレットの整理。 v0.0.5: 120Hz ページの実際の表示 FPS 測定 UI（timestats 開始・結果表示・オフ、投票・有効モード・実際の表示 FPS の三者対照と正直な判定）、ホーム画面のショートカット 3 種（120Hz ページ・アプリプリセット再適用・診断要約コピー）、新しい権限なしでアプリ起動時に boot id を比べて出す再起動後プリセット再適用バナー（既定オフ）、深い監査の修正（60Hz 下限の正規化・timestats 小数境界・リダイレクト切断リーク・broker stderr デッドロック・ビジールック競合）。", "SmoothOS v0.0.5 เป็นรุ่นดัดแปลงจาก qoqoqi/android-frame-interpolation v0.25 (เอนจิน 2) ต้นฉบับเป็น GPL-3.0-or-later พร้อมข้อยกเว้นการให้เครดิต (LICENSE-EXCEPTION.md) ที่ใช้ได้โดยไม่ต้องเผยซอร์สหากระบุที่มา ไม่มีการรับประกัน\\n\\nสิ่งที่ SmoothOS แก้: แพ็กเกจ dev.warage.smoothos, ปลดล็อก TouchIdle ของ ColorOS 17 (รูทชั่วคราว, nsenter bind-mount, รีบูตซอฟต์), ป้องกันรีเฟรชเรตเมื่อไม่รูท, กำหนดรีเฟรชเรตตามแอปเมื่อไม่รูท (oplusscreenmode 12), ตรวจโหมดใช้งานจริง (cmd display get-active-mode 0), กลยุทธ์ค่าพิเศษ 1 ของรีเฟรชเรตสูงสุด, 6 ภาษา, ธีมขาว/ดำล้วน, ตั้งค่าแบบพับ, อัปเดตอัตโนมัติ WaraGe/SmoothOS, สำรอง/คืนค่าการตั้งค่า, ปิดข้อมูลอ่อนไหวในการวินิจฉัย, ตัวช่วยคำสั่ง,  ไอคอนใหม่ v0.0.3: ไทล์โหวต 120Hz ใน Quick Settings (SmoothOsTileService), ตรวจรีเฟรชเรตที่อุปกรณ์รองรับและปิดชิปที่ไม่รองรับอัตโนมัติ, การวินิจฉัย dumpsys display, จำกัดอัตราขยายตัวอักษร (ป๊อปอัป 1.25×, ปุ่ม/ชิป 1.2×), ไดอะล็อกสีทึบเลื่อนได้จำกัดความสูง, เสริมการปิดข้อมูลและพาร์เซอร์ v0.0.4: บันทึกพรีเซ็ตรีเฟรชเรตตามแอปถาวรและใช้ปุ่มด้านบนหน้า 120Hz เพื่อนำไปใช้ซ้ำในครั้งเดียว (สรุปผลรายแอปที่สำเร็จ/ถูกปฏิเสธ พร้อมคำเตือนโหวตทั้งระบบ), เพิ่มฟิลด์พรีเซ็ตแอปแบบไม่บังคับใน JSON สำรอง (allowlist ชื่อแพ็กเกจ, rateId, สูงสุด 128 รายการ), วินิจฉัยอัตราการแสดงผลจริงจาก SurfaceFlinger timestats, ตรวจอัปเดตลองซ้ำใน 5 วินาทีและบันทึกสาเหตุลงการวินิจฉัย, allowlist ของการเปลี่ยนเส้นทางและล้างไฟล์ .part/.prev, แก้ ReDoS ให้เป็นเวลาเชิงเส้น (regex ค่าลับในเครื่องหมายคำพูด, serviceResult), จัดพาเลตต์ขาว/ดำล้วน v0.0.5: UI วัด FPS ที่แสดงจริงบนหน้า 120Hz (เริ่ม·ดูผล·ปิด timestats เทียบโหวต·โหมดใช้งานจริง·FPS ที่แสดงจริงพร้อมคำตัดสินตรงไปตรงมา), ทางลัดแอปบนหน้าจอหลัก 3 รายการ (หน้า 120Hz·ใช้พรีเซ็ตแอปซ้ำ·คัดลอกสรุปการวินิจฉัย), แบนเนอร์ใช้พรีเซ็ตซ้ำหลังรีบูตโดยไม่เพิ่มสิทธิ์ (เทียบ boot id ตอนเปิดแอป ค่าเริ่มต้นปิด) และการแก้จากการตรวจเชิงลึก (ปรับ floor 60Hz, ขอบทศนิยม timestats, รั่วการเชื่อมต่อเมื่อเปลี่ยนเส้นทาง, stderr ค้างใน broker, แข่งกันของล็อก busy)"},
            {"s_credit_upstream", "원본 소스 보기", "Open upstream source", "查看上游源码", "開啟上游原始碼", "上流ソースを見る", "เปิดซอร์สต้นฉบับ"},
            {"s_credit_self", "SmoothOS 소스 보기", "Open SmoothOS source", "查看 SmoothOS 源码", "開啟 SmoothOS 原始碼", "SmoothOS ソースを見る", "เปิดซอร์ส SmoothOS"},
            {"s_credit_legal", "라이선스 전문 보기", "Read the full license texts", "查看许可证全文", "查看授權全文", "ライセンス全文を見る", "ดูข้อความสัญญาอนุญาตเต็ม"},
            {"s_unknown", "모름", "Unknown", "未知", "未知", "不明", "ไม่ทราบ"},
            {"s_yes", "예", "Yes", "是", "是", "はい", "ใช่"},
            {"s_no", "아니요", "No", "否", "否", "いいえ", "ไม่"},
            {"s_applied", "적용됨", "Applied", "已应用", "已套用", "適用済み", "ใช้แล้ว"},
            {"s_not_applied", "미적용", "Not applied", "未应用", "未套用", "未適用", "ยังไม่ใช้"},
            {"s_on", "켜짐", "On", "开", "開", "オン", "เปิด"},
            {"s_off", "꺼짐", "Off", "关", "關", "オフ", "ปิด"},
            {"s_ok", "확인", "OK", "确定", "確定", "OK", "ตกลง"},
            {"s_cancel", "취소", "Cancel", "取消", "取消", "キャンセル", "ยกเลิก"},
            {"s_close", "닫기", "Close", "关闭", "關閉", "閉じる", "ปิด"},
            {"s_tile_voted", "SmoothOS 120Hz 투표됨", "SmoothOS 120Hz voted", "SmoothOS 已投 120Hz", "SmoothOS 已投 120Hz", "SmoothOS 120Hz 投票済み", "SmoothOS โหวต 120Hz แล้ว"},
            {"s_tile_default", "SmoothOS 기본", "SmoothOS default", "SmoothOS 默认", "SmoothOS 預設", "SmoothOS 既定", "SmoothOS ค่าเริ่มต้น"},
            {"s_tile_need", "SmoothOS 브로커 필요", "SmoothOS helper needed", "SmoothOS 需要助手", "SmoothOS 需要輔助程式", "SmoothOS ヘルパーが必要", "SmoothOS ต้องมีตัวช่วย"},
            {"s_tile_working", "SmoothOS 처리 중…", "SmoothOS working…", "SmoothOS 处理中…", "SmoothOS 處理中…", "SmoothOS 処理中…", "SmoothOS กำลังทำงาน…"},
            {"s_tile_caveat", "투표 ≠ 실제 120Hz 고정", "Vote ≠ locked 120Hz", "投票 ≠ 实际锁定 120Hz", "投票 ≠ 實際鎖定 120Hz", "投票 ≠ 実際の 120Hz 固定", "โหวต ≠ ล็อก 120Hz จริง"},
            {"s_modes_supported", "지원 주사율: %1$s (최대 %2$s)", "Supported rates: %1$s (max %2$s)", "支持刷新率：%1$s（最高 %2$s）", "支援刷新率：%1$s（最高 %2$s）", "対応リフレッシュレート: %1$s（最大 %2$s）", "รีเฟรชเรตรองรับ: %1$s (สูงสุด %2$s)"},
            {"s_modes_unknown", "지원 주사율: 확인 불가", "Supported rates: unknown", "支持刷新率：无法确认", "支援刷新率：無法確認", "対応リフレッシュレート: 確認不可", "รีเฟรชเรตรองรับ: ตรวจสอบไม่ได้"},
            {"s_app_modes", "이 기기 지원 주사율: %1$s (최대 %2$s). 지원하지 않는 칩은 비활성 표시합니다.", "Rates this device supports: %1$s (max %2$s). Chips the panel does not support are disabled.", "本机支持的刷新率：%1$s（最高 %2$s）。不支持的芯片会灰显禁用。", "本機支援的刷新率：%1$s（最高 %2$s）。不支援的晶片會灰顯停用。", "この端末の対応リフレッシュレート: %1$s（最大 %2$s）。非対応のチップは無効に表示します。", "รีเฟรชเรตที่อุปกรณ์รองรับ: %1$s (สูงสุด %2$s) ชิปที่ไม่รองรับจะแสดงเป็นสีเทาและกดไม่ได้"},
            {"s_unsupported_chip", "%1$s (미지원 가능)", "%1$s (may be unsupported)", "%1$s（可能不支持）", "%1$s（可能不支援）", "%1$s（非対応の可能性）", "%1$s (อาจไม่รองรับ)"},
            {"s_app_rate_165", "165Hz", "165Hz", "165Hz", "165Hz", "165Hz", "165Hz"},
            {"s_app_vote_blocks", "120Hz 투표(전역)가 켜져 있는 동안에는 앱별 지정이 전역 투표에 덮일 수 있습니다(해외 실측: Hz120Switch). 앱별 지정 전에 투표를 끄는 것을 권장합니다.", "While the global 120 Hz vote is on, per-app rates can be overridden by it (reported by Hz120Switch). Turn the vote off before assigning per-app rates.", "120Hz 全局投票开启时，按应用设置可能被全局投票覆盖（Hz120Switch 实测）。建议分配按应用刷新率前先关闭投票。", "120Hz 全域投票開啟時，依應用程式設定可能被全域投票覆蓋（Hz120Switch 實測）。建議指定前先關閉投票。", "120Hz 投票（全体）がオンの間は、アプリ別指定が全体投票に上書きされる可能性があります（Hz120Switch の実測）。アプリ別指定の前に投票をオフにすることをおすすめします。", "ขณะโหวต 120Hz (ทั้งระบบ) เปิดอยู่ การกำหนดตามแอปอาจถูกโหวตทั้งระบบทับได้ (รายงานจริง Hz120Switch) แนะนำให้ปิดโหวตก่อนกำหนดตามแอป"},
            {"lang_ko", "한국어", "한국어", "한국어", "한국어", "한국어", "한국어"},
            {"lang_zhcn", "简体中文", "简体中文", "简体中文", "简体中文", "简体中文", "简体中文"},
            {"lang_zhtw", "繁體中文", "繁體中文", "繁體中文", "繁體中文", "繁體中文", "繁體中文"},
            {"lang_ja", "日本語", "日本語", "日本語", "日本語", "日本語", "日本語"},
            {"lang_th", "ไทย", "ไทย", "ไทย", "ไทย", "ไทย", "ไทย"},
            // v0.0.5: displayed-FPS measurement, reboot banner (no new permission) and app shortcuts
            {"s_fps_fold", "실제 표시 FPS 측정 (SurfaceFlinger timestats)", "Displayed FPS measurement (SurfaceFlinger timestats)", "实际显示 FPS 测量（SurfaceFlinger timestats）", "實際顯示 FPS 測量（SurfaceFlinger timestats）", "実際の表示 FPS 測定（SurfaceFlinger timestats）", "วัด FPS ที่แสดงจริง (SurfaceFlinger timestats)"},
            {"s_fps_about", "SurfaceFlinger의 timestats로 패널이 실제로 표시한 초당 프레임 수를 읽습니다. [측정 시작]은 --timestats -enable을 보내고, [측정 결과 보기]는 -dump -clear로 읽으며 카운터를 비웁니다. [측정 끄기]는 -disable입니다. 투표·활성 모드와 실제 표시 FPS를 나란히 비교하세요.", "Reads the frames per second the panel really presented from SurfaceFlinger timestats. [Start measurement] sends --timestats -enable; [Read result] reads with -dump -clear and resets the counters; [Stop measurement] sends -disable. Compare the vote, the active mode and the displayed fps side by side.", "通过 SurfaceFlinger 的 timestats 读取面板实际显示的每秒帧数。[开始测量] 发送 --timestats -enable，[查看结果] 用 -dump -clear 读取并清空计数器，[停止测量] 发送 -disable。请将投票、活动模式和实际显示 FPS 并排比较。", "透過 SurfaceFlinger 的 timestats 讀取面板實際顯示的每秒影格數。[開始測量] 傳送 --timestats -enable，[查看結果] 以 -dump -clear 讀取並清空計數器，[停止測量] 傳送 -disable。請將投票、啟用模式與實際顯示 FPS 並排比較。", "SurfaceFlinger の timestats から、パネルが実際に表示した 1 秒あたりのフレーム数を読みます。[測定開始] は --timestats -enable を送り、[測定結果を見る] は -dump -clear で読んでカウンターを消去し、[測定オフ] は -disable です。投票・有効モード・実際の表示 FPS を並べて比べてください。", "อ่านจำนวนเฟรมต่อวินาทีที่แผงแสดงจริงจาก SurfaceFlinger timestats [เริ่มวัด] ส่ง --timestats -enable [ดูผลวัด] อ่านด้วย -dump -clear และล้างตัวนับ [ปิดการวัด] ส่ง -disable เทียบสถานะโหวต โหมดใช้งานจริง และ FPS ที่แสดงจริงเคียงกัน"},
            {"s_fps_start", "측정 시작", "Start measurement", "开始测量", "開始測量", "測定開始", "เริ่มวัด"},
            {"s_fps_read", "측정 결과 보기", "Read result", "查看结果", "查看結果", "測定結果を見る", "ดูผลวัด"},
            {"s_fps_stop", "측정 끄기", "Stop measurement", "停止测量", "停止測量", "測定オフ", "ปิดการวัด"},
            {"s_fps_vote", "투표 상태", "Vote state", "投票状态", "投票狀態", "投票状態", "สถานะโหวต"},
            {"s_fps_vote_on", "켜짐 (앱에서 마지막으로 보낸 120Hz 투표)", "On (the 120 Hz vote this app last sent)", "开（本应用最后发送的 120Hz 投票）", "開（本應用程式最後傳送的 120Hz 投票）", "オン（このアプリが最後に送った 120Hz 投票）", "เปิด (โหวต 120Hz ที่แอปส่งล่าสุด)"},
            {"s_fps_vote_off", "꺼짐", "Off", "关", "關", "オフ", "ปิด"},
            {"s_fps_active", "활성 모드 (get-active-mode)", "Active mode (get-active-mode)", "活动模式（get-active-mode）", "啟用模式（get-active-mode）", "有効モード（get-active-mode）", "โหมดใช้งานจริง (get-active-mode)"},
            {"s_fps_shown", "실제 표시 FPS (timestats)", "Displayed FPS (timestats)", "实际显示 FPS（timestats）", "實際顯示 FPS（timestats）", "実際の表示 FPS（timestats）", "FPS ที่แสดงจริง (timestats)"},
            {"s_fps_none", "아직 측정 안 함", "Not measured yet", "尚未测量", "尚未測量", "未測定", "ยังไม่ได้วัด"},
            {"s_fps_off", "확인 불가 (timestats 꺼짐 또는 응답 없음)", "Unavailable (timestats off or no answer)", "无法确认（timestats 关闭或无响应）", "無法確認（timestats 關閉或無回應）", "確認不可（timestats オフまたは応答なし）", "ตรวจไม่ได้ (timestats ปิดหรือไม่ตอบ)"},
            {"s_fps_need", "보간 도우미 또는 임시 루팅(su)이 필요합니다.", "Needs the interpolation helper or temporary root (su).", "需要插帧助手或临时 root (su)。", "需要補幀助手或臨時 root (su)。", "補間ヘルパーか一時 root (su) が必要です。", "ต้องมีตัวช่วยแทรกเฟรมหรือรูทชั่วคราว (su)"},
            {"s_fps_fail", "측정 실패: ", "Measurement failed: ", "测量失败：", "測量失敗：", "測定に失敗: ", "วัดไม่สำเร็จ: "},
            {"s_fps_started", "측정을 시작했습니다. 몇 초 뒤 [측정 결과 보기]를 누르세요.", "Measurement started. Press [Read result] after a few seconds.", "已开始测量。几秒后请按[查看结果]。", "已開始測量。幾秒後請按[查看結果]。", "測定を開始しました。数秒後に[測定結果を見る]を押してください。", "เริ่มวัดแล้ว รอไม่กี่วินาทีแล้วกด [ดูผลวัด]"},
            {"s_fps_stopped", "측정을 껐습니다.", "Measurement stopped.", "已停止测量。", "已停止測量。", "測定をオフにしました。", "ปิดการวัดแล้ว"},
            {"s_fps_measured", "측정 결과: %1$s · %2$s", "Measured: %1$s · %2$s", "测量结果：%1$s · %2$s", "測量結果：%1$s · %2$s", "測定結果: %1$s · %2$s", "ผลวัด: %1$s · %2$s"},
            {"s_fps_match", "활성 모드와 일치", "matches the active mode", "与活动模式一致", "與啟用模式一致", "有効モードと一致", "ตรงกับโหมดใช้งานจริง"},
            {"s_fps_lower", "활성 모드(%1$s)보다 낮음 — TouchIdle SW 강등·정지 화면일 수 있음", "lower than the active mode (%1$s) — may be TouchIdle SW lowering or a still screen", "低于活动模式（%1$s）— 可能是 TouchIdle SW 降频或静止画面", "低於啟用模式（%1$s）— 可能是 TouchIdle SW 降頻或靜止畫面", "有効モード（%1$s）より低い — TouchIdle の SW 引き下げや静止画面の可能性", "ต่ำกว่าโหมดใช้งานจริง (%1$s) — อาจเป็น TouchIdle ลดแบบ SW หรือจอนิ่ง"},
            {"s_fps_diff", "활성 모드(%1$s)와 다름", "differs from the active mode (%1$s)", "与活动模式（%1$s）不同", "與啟用模式（%1$s）不同", "有効モード（%1$s）と異なる", "ต่างจากโหมดใช้งานจริง (%1$s)"},
            {"s_fps_top", "최대 주사율에 가까움", "close to the panel maximum", "接近最高刷新率", "接近最高刷新率", "最大リフレッシュレートに近い", "ใกล้รีเฟรชเรตสูงสุด"},
            {"s_fps_low", "최대 주사율(%1$s)보다 낮음", "below the panel maximum (%1$s)", "低于最高刷新率（%1$s）", "低於最高刷新率（%1$s）", "最大リフレッシュレート（%1$s）より低い", "ต่ำกว่ารีเฟรชเรตสูงสุด (%1$s)"},
            {"s_fps_unknown_v", "판정 불가", "cannot tell", "无法判定", "無法判定", "判定不可", "ตัดสินไม่ได้"},
            {"s_fps_hint", "TouchIdle은 마지막 터치 후 2.5~3.5초에 60Hz로 내립니다. 터치 직후와 4초 이상 손을 뗀 뒤를 각각 측정해 비교하세요(해외 실측: 터치 중 120 → 손 뗀 뒤 15초 60 fps, 이때는 투표를 보내도 60으로 남음). SurfaceFlinger timestats는 -enable로 켜고 -dump -clear로 읽으면 카운터가 초기화됩니다.", "TouchIdle lowers the rate to 60 Hz 2.5–3.5 s after the last touch. Measure right after touching and again after 4+ s without touch and compare (reported abroad: 120 fps while touching → 60 fps 15 s after lifting, and a vote did not bring it back). SurfaceFlinger timestats is turned on with -enable, and -dump -clear reads and resets the counters.", "TouchIdle 会在最后一次触摸后 2.5~3.5 秒降到 60Hz。请分别测量触摸刚结束和松手 4 秒以上两种情况并比较（海外实测：触摸中 120 → 松手 15 秒后 60 fps，此时发送投票仍停留在 60）。SurfaceFlinger timestats 用 -enable 开启，用 -dump -clear 读取并清空计数器。", "TouchIdle 會在上次觸控後 2.5~3.5 秒降到 60Hz。請分別測量剛觸控後與鬆手 4 秒以上兩種情況並比較（海外實測：觸控中 120 → 鬆手 15 秒後 60 fps，此時傳送投票仍停在 60）。SurfaceFlinger timestats 以 -enable 開啟，-dump -clear 讀取並清空計數器。", "TouchIdle は最後のタッチから 2.5〜3.5 秒後に 60Hz へ下げます。タッチ直後と 4 秒以上手を離した後をそれぞれ測定して比べてください（海外実測: タッチ中 120 → 離して 15 秒後 60 fps、このとき投票を送っても 60 のまま）。SurfaceFlinger timestats は -enable でオン、-dump -clear で読むとカウンターが初期化されます。", "TouchIdle ลดเป็น 60Hz ราว 2.5–3.5 วินาทีหลังแตะครั้งสุดท้าย ให้วัดทันทีหลังแตะและวัดอีกครั้งหลังไม่แตะ 4 วินาทีขึ้นไปแล้วเทียบกัน (รายงานจริงต่างประเทศ: แตะอยู่ 120 → ปล่อยมือ 15 วินาที 60 fps และส่งโหวตก็ยังได้ 60) SurfaceFlinger timestats เปิดด้วย -enable และอ่านด้วย -dump -clear จะรีเซ็ตตัวนับ"},
            {"s_reboot_banner", "기기가 다시 켜졌습니다. 저장한 앱 프리셋(%1$d개)을 다시 적용할까요?", "The device started again. Re-apply the %1$d saved app presets?", "设备已重新启动。要重新应用已保存的 %1$d 个应用预设吗？", "裝置已重新啟動。要重新套用已儲存的 %1$d 個應用預設嗎？", "端末が再起動しました。保存したアプリプリセット %1$d 件を再適用しますか？", "อุปกรณ์เปิดเครื่องใหม่ ต้องการใช้พรีเซ็ตแอปที่บันทึกไว้ %1$d รายการซ้ำหรือไม่"},
            {"s_reboot_apply", "다시 적용", "Re-apply", "重新应用", "重新套用", "再適用", "ใช้ซ้ำ"},
            {"s_reboot_notice", "재부팅 후 앱 프리셋 재적용 안내 (기본 OFF)", "Offer app preset re-apply after a reboot (default OFF)", "重启后提示重新应用应用预设（默认关闭）", "重開機後提示重新套用應用預設（預設關閉）", "再起動後のアプリプリセット再適用を案内（既定オフ）", "แจ้งใช้พรีเซ็ตแอปซ้ำหลังรีบูต (ค่าเริ่มต้นปิด)"},
            {"s_reboot_notice_about", "켤 때만: 새 권한·부팅 알림 없이 앱 실행 시 커널 boot_id(부팅 시각 비교로 대체)를 확인해 120Hz 페이지 위에 배너를 띄웁니다. 배너의 [다시 적용]으로 저장한 프리셋을 보냅니다. 앱을 열지 않으면 아무 일도 하지 않습니다.", "Only when on: with no new permission and no boot notification, the app compares the kernel boot id (falling back to the boot time) when opened and shows a banner at the top of the 120Hz page. [Re-apply] there sends the saved presets. Nothing happens unless you open the app.", "仅在开启时：不新增权限、不发开机通知，应用打开时检查内核 boot_id（以开机时间比较作为后备），并在 120Hz 页顶部显示横幅。点横幅中的[重新应用]可发送已保存预设。不打开应用则什么也不做。", "僅在開啟時：不新增權限、不發開機通知，應用程式開啟時檢查核心 boot_id（以開機時間比較作為後備），並在 120Hz 頁頂端顯示橫幅。點橫幅中的[重新套用]可傳送已儲存預設。不開啟應用程式則什麼也不做。", "オンのときだけ: 新しい権限や起動通知は使わず、アプリを開いたときにカーネルの boot_id（起動時刻の比較に代替）を確かめて 120Hz ページ上部にバナーを出します。バナーの [再適用] で保存済みプリセットを送ります。アプリを開かなければ何もしません。", "เฉพาะเมื่อเปิด: ไม่เพิ่มสิทธิ์และไม่มีการแจ้งเตือนตอนบูต แอปจะตรวจ kernel boot_id (เทียบเวลาบูตเป็นทางเลือกสำรอง) ตอนเปิดและแสดงแบนเนอร์บนหน้า 120Hz กด [ใช้ซ้ำ] เพื่อส่งพรีเซ็ตที่บันทึกไว้ หากไม่เปิดแอปจะไม่ทำอะไร"},
            {"s_sc_120", "120Hz 페이지 열기", "Open the 120Hz page", "打开 120Hz 页面", "開啟 120Hz 頁面", "120Hz ページを開く", "เปิดหน้า 120Hz"},
            {"s_sc_120_short", "120Hz", "120Hz", "120Hz", "120Hz", "120Hz", "120Hz"},
            {"s_sc_reapply", "앱 프리셋 재적용 (%1$d개)", "Re-apply app presets (%1$d)", "重新应用应用预设（%1$d 个）", "重新套用應用預設（%1$d 個）", "アプリプリセット再適用（%1$d 件）", "ใช้พรีเซ็ตแอปซ้ำ (%1$d)"},
            {"s_sc_reapply_short", "프리셋 재적용", "Re-apply presets", "重新应用预设", "重新套用預設", "プリセット再適用", "ใช้พรีเซ็ตซ้ำ"},
            {"s_sc_diag", "진단 요약 복사", "Copy diagnostics summary", "复制诊断摘要", "複製診斷摘要", "診断要約をコピー", "คัดลอกสรุปการวินิจฉัย"},
            {"s_sc_diag_short", "진단 복사", "Copy diagnostics", "复制诊断", "複製診斷", "診断コピー", "คัดลอกการวินิจฉัย"},
            {"s_sc_reapply_q", "앱 프리셋 다시 적용", "Re-apply app presets", "重新应用应用预设", "重新套用應用預設", "アプリプリセットを再適用", "ใช้พรีเซ็ตแอปซ้ำ"}};

    /** A SmoothOS sentence in the resolved language (6 languages). Unknown key returns the key itself. */
    static String s(String key) {
        final String[] row = row(key);
        if (row == null) return key;
        return row[index(resolved())];
    }

    static String f(String key, Object... args) {
        String s = s(key);
        for (int i = 0; i < args.length; ++i) s = s.replace("%" + (i + 1) + "%s", String.valueOf(args[i]));
        // Android's String.format style is used by a few rows (%1$d, %2$s)
        try {
            return String.format(Locale.ROOT, s, args);
        } catch (RuntimeException e) {
            return s;
        }
    }

    private static String[] row(String key) {
        for (String[] r : SIX) if (r[0].equals(key)) return r;
        return null;
    }

    private static int index(String code) {
        switch (code) {
            case "ko": return 1;
            case "en": return 2;
            case "zh-CN": return 3;
            case "zh-TW": return 4;
            case "ja": return 5;
            case "th": return 6;
            default: return 2;
        }
    }

    /** For tests: how many rows, and that every row has all six translations. */
    static int rowCount() {
        return SIX.length;
    }

    static String[] rowAt(int i) {
        return SIX[i];
    }

    static String raw(String key, int column) {
        final String[] r = row(key);
        return r == null ? null : r[column];
    }

    private Lang() {
    }
}
