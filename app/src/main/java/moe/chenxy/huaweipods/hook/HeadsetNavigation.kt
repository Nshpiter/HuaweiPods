package moe.chenxy.huaweipods.hook

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import moe.chenxy.huaweipods.BuildConfig
import moe.chenxy.huaweipods.utils.miuiStrongToast.data.HuaweiPodsAction

/** 宿主只传设备地址，模块在本机配对列表中确认机型。 */
internal fun Context.openHuaweiHeadsetDetails(address: String) {
    val normalized = address.trim().uppercase()
    require(BluetoothAdapter.checkBluetoothAddress(normalized))
    startActivity(Intent(HuaweiPodsAction.ACTION_OPEN_DEVICE_SETTINGS).apply {
        setClassName(BuildConfig.APPLICATION_ID, "${BuildConfig.APPLICATION_ID}.MainActivity")
        putExtra("address", normalized)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    })
}
