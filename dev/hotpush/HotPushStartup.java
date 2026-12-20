/**
 * Loaded when the game starts (-javaagent in CurseForge, see dev/LIVE_UPDATES.md). Its being there is the fix: an agent
 * that asks to redefine classes at startup makes the JetBrains Java keep every class's method order from the first class
 * on. Without it, classes loaded before the first push keep none, and a push that makes the Java rebuild one of them
 * (a subclass or lambda of a swapped class) crashes the game in JvmtiClassFileReconstituter::write_method_infos.
 */
public final class HotPushStartup {
    public static void premain(String args) { System.setProperty("hotpush.startup", "on"); }
}
