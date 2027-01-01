from drv import *
PKG="com.example.coloros17dialer"
quiet()
say("KQ", adb("install","-r","-g","/tmp/out/app.apk",timeout=300).replace("\n"," "))
sh(f"cmd role add-role-holder android.app.role.DIALER {PKG}"); time.sleep(2)
def alive(): return "emulator" in subprocess.run(["adb","devices"],capture_output=True,text=True).stdout
for lan in range(2):
    adb("emu","gsm","call","0912348412"); time.sleep(5); shot(f"{lan}_goiden"); say("KQ goi den", alive())
    sh("input keyevent 5"); time.sleep(5); shot(f"{lan}_danggoi"); say("KQ dang goi", alive(), sh("dumpsys activity activities | grep -m1 topResumed").strip())
    say("KQ mo", sh(f"su 0 am start -n {PKG}/.ui.InCallActivity").replace("\n"," ")); 
    for k in range(4): time.sleep(2); shot(f"{lan}_manhinh{k}"); say("KQ man hinh goi", k, alive(), sh("dumpsys activity activities | grep -m1 topResumed").strip())
    adb("emu","gsm","cancel","0912348412"); time.sleep(4); say("KQ het goi", alive())
crash("goi"); say("KQ problems", problems)
