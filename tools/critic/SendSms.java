import android.content.*; import android.os.*;
/** Hands Daftar a made-up SMS as the phone would. Run as root with app_process, on an emulator only. */
public class SendSms {
  public static void main(String[] a) throws Exception {
    Looper.prepareMainLooper();
    Class<?> at = Class.forName("android.app.ActivityThread"); Object t = at.getMethod("systemMain").invoke(null);
    Context c = (Context) at.getMethod("getSystemContext").invoke(t);
    byte[][] p = new byte[a.length - 1][];
    for (int i = 1; i < a.length; i++) { p[i - 1] = new byte[a[i].length() / 2]; for (int j = 0; j < p[i - 1].length; j++) p[i - 1][j] = (byte) Integer.parseInt(a[i].substring(2 * j, 2 * j + 2), 16); }
    Intent i = new Intent("android.provider.Telephony.SMS_RECEIVED").setComponent(new ComponentName(a[0], a[0] + ".capture.SmsReceiver"));
    i.putExtra("pdus", p); i.putExtra("format", "3gpp"); i.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
    c.sendBroadcast(i); Thread.sleep(500); System.out.println("sent"); System.exit(0);
  }
}
