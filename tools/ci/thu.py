from drv import *
PKG="com.example.coloros17dialer"
try:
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
        sh(f"monkey -p {PKG} -c android.intent.category.LAUNCHER 1"); time.sleep(6 if tag=="toi" else 4)
        for t in ("Để sau","Bỏ qua","Đóng","Hủy","Cho phép","Allow"): tap(t,True,need=False,wait=.8) if find(t,True) is not None else None
        crash("mở "+tag); shot(f"{tag}_1_ganday"); scroll(500); shot(f"{tag}_2_cuon",0.3)
        L=["Gần đây","Danh bạ","Khiên","Cài đặt"]
        for i,l in enumerate(L[1:],2): tap(l,True); shot(f"{tag}_{i+1}_{['','','danhba','khien','caidat'][i]}"); crash(l)
        scroll(900); shot(f"{tag}_6_caidat2")
        tap("Gần đây",True); dock_demo(L,f"{tag}_dock")
        tap("Gần đây",True); tap("Mở bàn phím số",True); shot(f"{tag}_7_banphim",1); crash("bàn phím")
        sh("input keyevent 4")
except Exception: bad(traceback.format_exc())
finish()
