package com.cameratest.multicam;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.cameratest.core.DeviceIdentity;
import com.cameratest.core.DeviceInfo;
import com.cameratest.core.EndpointInfo;
import com.serenegiant.usb.UvcTopology;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Standard Android USB Host enumeration and permission flow. */
public final class UsbDeviceRepository {
    public static final String ACTION_USB_PERMISSION = "com.cameratest.multicam.USB_PERMISSION";

    public interface Listener {
        void onDevicesChanged(List<DeviceInfo> devices);
        void onPermissionResult(DeviceInfo device, boolean granted);
        void onDeviceDetached(String deviceName);
    }

    private final Context context;
    private final UsbManager manager;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, DeviceInfo> currentByName = new HashMap<String, DeviceInfo>();
    private long generation;
    private boolean registered;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context receiverContext, Intent intent) {
            String action = intent.getAction();
            UsbDevice device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
            if (ACTION_USB_PERMISSION.equals(action)) {
                if (device != null) {
                    DeviceInfo info = currentByName.get(device.getDeviceName());
                    if (info != null) {
                        DeviceInfo updated = fromAndroid(device, info.getAttachGeneration());
                        currentByName.put(device.getDeviceName(), updated);
                        listener.onPermissionResult(updated,
                                intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false));
                    }
                    scan();
                }
            } else if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(action)) {
                if (device != null) listener.onDeviceDetached(device.getDeviceName());
                scan();
            } else if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(action)) {
                scan();
            }
        }
    };

    public UsbDeviceRepository(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        manager = (UsbManager) context.getSystemService(Context.USB_SERVICE);
    }

    public void start() {
        if (registered) return;
        IntentFilter filter = new IntentFilter();
        filter.addAction(ACTION_USB_PERMISSION);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        context.registerReceiver(receiver, filter);
        registered = true;
        scan();
    }

    public void stop() {
        if (!registered) return;
        context.unregisterReceiver(receiver);
        registered = false;
    }

    public void scan() {
        if (manager == null) {
            listener.onDevicesChanged(Collections.<DeviceInfo>emptyList());
            return;
        }
        try {
            Map<String, UsbDevice> devices = manager.getDeviceList();
            Map<String, DeviceInfo> next = new HashMap<String, DeviceInfo>();
            for (UsbDevice device : devices.values()) {
                if (!isUvc(device)) continue;
                DeviceInfo previous = currentByName.get(device.getDeviceName());
                long attachGeneration = previous == null ? ++generation : previous.getAttachGeneration();
                DeviceInfo info = fromAndroid(device, attachGeneration);
                next.put(device.getDeviceName(), info);
            }
            currentByName.clear();
            currentByName.putAll(next);
            listener.onDevicesChanged(DeviceIdentity.deduplicateScan(currentByName.values()));
        } catch (RuntimeException error) {
            Log.e("MultiUvcUsb", "USB 扫描失败", error);
            listener.onDevicesChanged(Collections.<DeviceInfo>emptyList());
        }
    }

    public List<DeviceInfo> currentDevices() {
        return new ArrayList<DeviceInfo>(currentByName.values());
    }

    public DeviceInfo find(String attachmentKey) {
        for (DeviceInfo device : currentByName.values()) {
            if (device.getAttachmentKey().equals(attachmentKey)) return device;
        }
        return null;
    }

    public DeviceInfo findByName(String deviceName) { return currentByName.get(deviceName); }

    public void requestPermission(DeviceInfo device) {
        UsbDevice usbDevice = manager.getDeviceList().get(device.getDeviceName());
        if (usbDevice == null) { listener.onPermissionResult(device, false); return; }
        Intent intent = new Intent(ACTION_USB_PERMISSION).setPackage(context.getPackageName());
        PendingIntent pending = PendingIntent.getBroadcast(context, device.getDeviceId(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT);
        manager.requestPermission(usbDevice, pending);
    }

    public UsbDevice androidDevice(DeviceInfo device) {
        return manager.getDeviceList().get(device.getDeviceName());
    }

    public UsbDeviceConnection openConnection(DeviceInfo device) {
        UsbDevice usbDevice = androidDevice(device);
        return usbDevice == null || !manager.hasPermission(usbDevice) ? null : manager.openDevice(usbDevice);
    }

    public DeviceInfo withTopology(DeviceInfo old, Integer busNumber, List<Integer> ports, String topologyPath) {
        DeviceInfo updated = new DeviceInfo(old.getAttachmentKey(), old.getDeviceId(), old.getDeviceName(),
                old.getAttachGeneration(), old.getVid(), old.getPid(), old.getSerial(), old.getProductName(),
                busNumber, ports, topologyPath, old.hasPermission(), old.getEndpoints());
        currentByName.put(old.getDeviceName(), updated);
        return updated;
    }

    private DeviceInfo fromAndroid(UsbDevice device, long attachGeneration) {
        boolean permission = manager.hasPermission(device);
        String serial = null;
        if (permission) {
            try { serial = device.getSerialNumber(); }
            catch (SecurityException ignored) { }
        }
        DeviceInfo previous = currentByName.get(device.getDeviceName());
        boolean sameAttachment = previous != null && previous.getAttachGeneration() == attachGeneration;
        Integer busNumber = sameAttachment ? previous.getBusNumber() : null;
        List<Integer> ports = sameAttachment ? previous.getPortNumbers() : Collections.<Integer>emptyList();
        String topologyPath = sameAttachment ? previous.getTopologyPath() : null;
        if (topologyPath == null) {
            UvcTopology topology = SysfsTopologyReader.read(device.getDeviceName());
            if (topology.isStable()) {
                busNumber = topology.getBusNumber();
                ports = new ArrayList<Integer>();
                for (int port : topology.getPortNumbers()) ports.add(port);
                topologyPath = topology.getPath();
            }
        }
        return new DeviceInfo(DeviceIdentity.attachmentKey(device.getDeviceName(), attachGeneration),
                device.getDeviceId(), device.getDeviceName(), attachGeneration,
                device.getVendorId(), device.getProductId(), serial, device.getProductName(),
                busNumber, ports, topologyPath, permission, endpoints(device));
    }

    private static boolean isUvc(UsbDevice device) {
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            UsbInterface usbInterface = device.getInterface(i);
            if (usbInterface.getInterfaceClass() == UsbConstants.USB_CLASS_VIDEO) return true;
        }
        return false;
    }

    private static List<EndpointInfo> endpoints(UsbDevice device) {
        List<EndpointInfo> result = new ArrayList<EndpointInfo>();
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            UsbInterface usbInterface = device.getInterface(i);
            if (usbInterface.getInterfaceClass() != UsbConstants.USB_CLASS_VIDEO) continue;
            for (int j = 0; j < usbInterface.getEndpointCount(); j++) {
                UsbEndpoint endpoint = usbInterface.getEndpoint(j);
                result.add(new EndpointInfo(endpoint.getAddress(),
                        endpoint.getDirection() == UsbConstants.USB_DIR_IN ? EndpointInfo.Direction.IN : EndpointInfo.Direction.OUT,
                        transferType(endpoint.getType()), endpoint.getMaxPacketSize(), endpoint.getInterval()));
            }
        }
        return result;
    }

    private static EndpointInfo.TransferType transferType(int type) {
        switch (type) {
            case UsbConstants.USB_ENDPOINT_XFER_BULK: return EndpointInfo.TransferType.BULK;
            case UsbConstants.USB_ENDPOINT_XFER_ISOC: return EndpointInfo.TransferType.ISOCHRONOUS;
            case UsbConstants.USB_ENDPOINT_XFER_INT: return EndpointInfo.TransferType.INTERRUPT;
            default: return EndpointInfo.TransferType.UNKNOWN;
        }
    }
}
