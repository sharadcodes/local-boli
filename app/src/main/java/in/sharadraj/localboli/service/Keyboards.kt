package `in`.sharadraj.localboli.service

import android.content.Context
import android.provider.Settings
import android.view.inputmethod.InputMethodManager

/** Our keyboard is switched on in Android's list of keyboards. */
fun Context.hasKeyboard() = getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == packageName }

/** Our keyboard is the one that opens. */
fun Context.usesKeyboard() = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/") == true
