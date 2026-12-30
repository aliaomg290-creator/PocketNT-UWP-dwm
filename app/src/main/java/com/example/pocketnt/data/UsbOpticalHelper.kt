package com.example.pocketnt.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager

data class UsbOpticalDrive(
    val device: UsbDevice,
    val iface: UsbInterface,
    val bulkIn: UsbEndpoint,
    val bulkOut: UsbEndpoint
) {
    fun summary(): String = String.format(
        "%04x:%04x (%s)",
        device.vendorId,
        device.productId,
        device.productName ?: "Optical Drive"
    )
}

object UsbOpticalHelper {
    const val ACTION_PERMISSION = "com.example.pocketnt.USB_OPTICAL_PERMISSION"
    private const val SUBCLASS_ATAPI_MMC = 0x02
    private const val SUBCLASS_SFF_8070I = 0x05
    private const val SUBCLASS_SCSI = 0x06
    private const val PROTOCOL_BULK_ONLY = 0x50

    fun findDrives(ctx: Context): List<UsbOpticalDrive> {
        val usb = ctx.getSystemService(UsbManager::class.java) ?: return emptyList()
        val found = mutableListOf<UsbOpticalDrive>()
        for (dev in usb.deviceList.values) {
            for (i in 0 until dev.interfaceCount) {
                val iface = dev.getInterface(i)
                if (iface.interfaceClass != UsbConstants.USB_CLASS_MASS_STORAGE) continue
                val sub = iface.interfaceSubclass
                if (sub != SUBCLASS_ATAPI_MMC && sub != SUBCLASS_SFF_8070I && sub != SUBCLASS_SCSI) continue
                if (iface.interfaceProtocol != PROTOCOL_BULK_ONLY) continue
                var epIn: UsbEndpoint? = null
                var epOut: UsbEndpoint? = null
                for (e in 0 until iface.endpointCount) {
                    val ep = iface.getEndpoint(e)
                    if (ep.type != UsbConstants.USB_ENDPOINT_XFER_BULK) continue
                    if (ep.direction == UsbConstants.USB_DIR_IN && epIn == null) epIn = ep
                    if (ep.direction == UsbConstants.USB_DIR_OUT && epOut == null) epOut = ep
                }
                if (epIn != null && epOut != null) {
                    found.add(UsbOpticalDrive(dev, iface, epIn, epOut))
                    break
                }
            }
        }
        return found
    }

    fun hasPermission(ctx: Context, drive: UsbOpticalDrive): Boolean {
        val usb = ctx.getSystemService(UsbManager::class.java) ?: return false
        return usb.hasPermission(drive.device)
    }

    fun requestPermission(ctx: Context, drive: UsbOpticalDrive) {
        val usb = ctx.getSystemService(UsbManager::class.java) ?: return
        val intent = Intent(ACTION_PERMISSION).setPackage(ctx.packageName)
        val pi = PendingIntent.getBroadcast(
            ctx,
            drive.device.deviceId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        usb.requestPermission(drive.device, pi)
    }
}
