from drv import *
PKG="com.example.coloros17dialer"
def ensure():
    if PKG not in sh("dumpsys activity activities | grep -m1 topResumed"): sh(f"monkey -p {PKG} -c android.intent.category.LAUNCHER 1"); time.sleep(5)
def back(): sh("input keyevent 4"); time.sleep(1); ensure()
try:
    quiet()
    say(adb("install","-r","-g","/tmp/out/app.apk",timeout=300))
    for p in "READ_CONTACTS WRITE_CONTACTS READ_CALL_LOG WRITE_CALL_LOG READ_PHONE_STATE CALL_PHONE POST_NOTIFICATIONS READ_PHONE_NUMBERS SEND_SMS RECORD_AUDIO ANSWER_PHONE_CALLS".split(): sh(f"pm grant {PKG} android.permission.{p}")
    names=["An Nguyễn","Bình Trần","Chi Lê","Dũng Phạm","Giang Hoàng","Hà Vũ","Khánh Đỗ","Lan Bùi","Minh Đặng","Nga Ngô","Phúc Dương","Quân Lý","Sơn Hồ","Trang Mai","Uyên Tạ","Việt Phan"]
    now=int(time.time()*1000)
    for i,n in enumerate(names):
        num=f"09{12345670+i*1371}"
        sh("content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s: --bind account_name:s:")
        rid=re.findall(r"_id=(\d+)",sh("content query --uri content://com.android.contacts/raw_contacts --projection _id"))[-1]
        sh(f"content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:{rid} --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'{n}'")
        sh(f"content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:{rid} --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:{num}")
        sh(f"content insert --uri content://call_log/calls --bind number:s:{num} --bind date:l:{now-i*5400000} --bind type:i:{1+i%3} --bind duration:i:{35*i} --bind new:i:0")
    sh(f"cmd role add-role-holder android.app.role.DIALER {PKG}")
    for mode,tag in (("yes","toi"),("no","sang")):
        sh(f"cmd uimode night {mode}"); time.sleep(1)
        sh(f"am force-stop {PKG}"); sh("logcat -b crash -c")
        xml=f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><boolean name="onboarding_v1_shown" value="true" /><string name="glass_theme_mode">{"light" if tag=="sang" else "smoked_slate"}</string></map>'
        open("/tmp/p.xml","w").write(xml); adb("push","/tmp/p.xml","/data/local/tmp/p.xml"); sh("chmod 644 /data/local/tmp/p.xml")
        say(sh(f"su 0 sh -c 'cd /data/data/{PKG} && mkdir -p shared_prefs && cat /data/local/tmp/p.xml > shared_prefs/coloros17_dialer_prefs.xml && chown -R $(stat -c %u:%g .) shared_prefs && restorecon -R shared_prefs'"))
        sh(f"monkey -p {PKG} -c android.intent.category.LAUNCHER 1"); time.sleep(6 if tag=="toi" else 4)
        crash("mở "+tag); time.sleep(2); shot(f"{tag}_0_hoi") if find("Mở cài đặt") is not None else None; tap("Đóng",True,need=False); idle_frames(PKG,"gần đây"); shot(f"{tag}_1_ganday"); scroll(500); shot(f"{tag}_2_cuon",2.5)
        L=["Gần đây","Danh bạ","Khiên","Cài đặt"]
        for i,l in enumerate(L[1:],2): tap(l,True); shot(f"{tag}_{i+1}_{['','','danhba','khien','caidat'][i]}"); crash(l)
        scroll(900); shot(f"{tag}_6_caidat2")
        tap("Danh bạ",True); tap("An Nguyễn",long=True); shot(f"{tag}_8_menu",1); tap("Nhắc gọi lại",True,wait=1.5,need=False); shot(f"{tag}_8b_nhac",.5); back()
        tap("An Nguyễn"); shot(f"{tag}_9_chitiet",1); tap("Nhắc gọi lại",True,wait=1.5); tap("2 giờ",True,wait=1); shot(f"{tag}_9b_nhac"); back(); back(); crash("danh bạ")
        tap("Gần đây",True); dock_demo(L,f"{tag}_dock")
        tap("Gần đây",True); tap("Mở bàn phím số",True); tap("3",True,wait=.4); tap("6",True,wait=.4); shot(f"{tag}_7_banphim",1); [tap(x,True,wait=.3) for x in "924888"]; shot(f"{tag}_7b_dayso",1.5); crash("bàn phím")
        back(); tap("Tìm kiếm",True,wait=1.5); sh("input text Chi"); shot(f"{tag}_a_tim",1.2); tap("Xong",True); 
        tap("Cài đặt",True,wait=1.5); tap("Tự cập nhật",True,wait=1.2); shot(f"{tag}_b_capnhat"); tap("Tự cập nhật",True,wait=1); tap("Mặt kính",wait=1.5,need=False); shot(f"{tag}_c_cuchi"); crash("ô cài đặt")
        [sh("input swipe 500 700 500 1700 200") for _ in range(3)]; time.sleep(.6); tap("Tìm kiếm",True,wait=1.5); sh("input text rung"); shot(f"{tag}_d_timcaidat",1.5); tap("Xong",True); crash("tìm cài đặt"); tap("Gần đây",True)
        adb("emu","gsm","call","0912348412"); time.sleep(5); shot(f"{tag}_e_goiden"); sh("input keyevent 5"); time.sleep(4); shot(f"{tag}_f_danggoi".replace(" ","")); tap("Đang gọi",wait=3,need=False); shot(f"{tag}_f2_manhinhgoi"); crash("cuộc gọi"); tap("Bàn phím",True,wait=1.5); [tap(x,True,wait=.35) for x in ("1","0","2","9","Thăng")]; shot(f"{tag}_f3_phimgoi",.1); tap("Che số đã bấm",True,wait=1); shot(f"{tag}_f4_che"); crash("phím trong cuộc gọi"); tap("Ẩn bàn phím",True,wait=1.5); shot(f"{tag}_f5_dongphim"); adb("emu","gsm","cancel","0912348412"); time.sleep(4); shot(f"{tag}_g_ketthuc"); back()
except Exception: bad(traceback.format_exc())
finish()
