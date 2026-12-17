package id.arus.personal

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

fun buildInjectMessage(title: String?, text: String?, bigText: String?): String =
    listOfNotNull(title, text, bigText).joinToString(" ")

fun resolveInjectAccount(pkg: String): String? = NoticeParser.accountForPackage(pkg)

class DebugInjectReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!BuildConfig.DEBUG || intent.action != ACTION_DEBUG_INJECT) return
        val pkg = intent.getStringExtra("pkg") ?: return
        val defaultAccount = resolveInjectAccount(pkg)
        if (defaultAccount == null) {
            Log.w(TAG, "Unknown notification package: $pkg")
            return
        }
        val title = intent.getStringExtra("title")
        val text = intent.getStringExtra("text")
        val bigText = intent.getStringExtra("bigText")
        val postTime = intent.getLongExtra("postTime", System.currentTimeMillis())
        val accountId = intent.getStringExtra("accountId") ?: defaultAccount
        val message = buildInjectMessage(title, text, bigText)
        val entry = notificationEntry(accountId, pkg, title, text, bigText, message, postTime) ?: return
        Ledger(context).add(entry)
        context.sendBroadcast(Intent(TransactionNotificationService.ACTION_LEDGER_CHANGED).setPackage(context.packageName))
    }

    companion object {
        const val ACTION_DEBUG_INJECT = "id.arus.personal.DEBUG_INJECT"
        private const val TAG = "ArusDebugInject"
    }
}
