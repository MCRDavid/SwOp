package com.android.internal.telephony;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.RemoteException;

/**
 * Stub of the hidden AIDL interface behind the "phone" system service.
 * Only the methods SwOp calls are declared. Signatures were checked against
 * ITelephony.aidl on AOSP android11-release, 12, 13, 14 and main (November 2026)
 * and are identical on all of them. Samsung may differ; that is what
 * Milestone 1 tests on a real device.
 */
public interface ITelephony extends IInterface {

    void setNetworkSelectionModeAutomatic(int subId) throws RemoteException;

    boolean setNetworkSelectionModeManual(int subId, OperatorInfo operatorInfo,
            boolean persistSelection) throws RemoteException;

    /** Returns TelephonyManager.NETWORK_SELECTION_MODE_* (0 unknown, 1 auto, 2 manual). */
    int getNetworkSelectionMode(int subId) throws RemoteException;

    /**
     * Blocking network scan (the older "available networks" query). Checked against
     * ITelephony.aidl on android11-release to android16-release and main (November 2026):
     * the signature is the same on all of them. The phone process checks
     * MODIFY_PHONE_STATE and the location permission of callingPackage, so pass the
     * package of the Shizuku uid ("com.android.shell"). Returns null when location is
     * switched off. Samsung behaviour unverified.
     */
    CellNetworkScanResult getCellNetworkScanResults(int subId, String callingPackage,
            String callingFeatureId) throws RemoteException;

    /**
     * Starts an incremental network scan; results arrive on messenger as they come in.
     * Android 13 (API 33) and later, checked on android13-release to android16-release
     * and main (November 2026). Returns the scan id, or -1 when refused softly.
     */
    int requestNetworkScan(int subId, boolean renounceFineLocationAccess,
            android.telephony.NetworkScanRequest request, android.os.Messenger messenger,
            IBinder binder, String callingPackage, String callingFeatureId)
            throws RemoteException;

    /** Android 11 and 12 form of requestNetworkScan (no renounceFineLocationAccess). */
    int requestNetworkScan(int subId, android.telephony.NetworkScanRequest request,
            android.os.Messenger messenger, IBinder binder, String callingPackage,
            String callingFeatureId) throws RemoteException;

    /** Same signature on android11-release to main (November 2026). */
    void stopNetworkScan(int subId, int scanId) throws RemoteException;

    abstract class Stub extends Binder implements ITelephony {
        public static ITelephony asInterface(IBinder obj) {
            throw new RuntimeException("Stub!");
        }
    }
}
