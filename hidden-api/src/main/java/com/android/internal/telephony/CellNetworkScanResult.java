package com.android.internal.telephony;

import android.os.Parcel;
import android.os.Parcelable;

import java.util.List;

/**
 * Stub of the hidden result of ITelephony.getCellNetworkScanResults. Only the members
 * SwOp uses are declared. Checked against AOSP android11-release and main (November 2026).
 */
public class CellNetworkScanResult implements Parcelable {
    public static final int STATUS_SUCCESS = 1;
    public static final int STATUS_RADIO_NOT_AVAILABLE = 2;
    public static final int STATUS_RADIO_GENERIC_FAILURE = 3;
    public static final int STATUS_UNKNOWN_ERROR = 4;

    public int getStatus() {
        throw new RuntimeException("Stub!");
    }

    public List<OperatorInfo> getOperators() {
        throw new RuntimeException("Stub!");
    }

    @Override
    public int describeContents() {
        throw new RuntimeException("Stub!");
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        throw new RuntimeException("Stub!");
    }

    public static final Creator<CellNetworkScanResult> CREATOR = null;
}
