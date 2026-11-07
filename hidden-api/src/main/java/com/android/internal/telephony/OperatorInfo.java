package com.android.internal.telephony;

import android.os.Parcel;
import android.os.Parcelable;

/**
 * Stub of the hidden framework class. Only the members SwOp uses are declared.
 * Checked against AOSP android11-release to main (November 2026).
 */
public class OperatorInfo implements Parcelable {
    public enum State {
        UNKNOWN,
        AVAILABLE,
        CURRENT,
        FORBIDDEN
    }

    /** stateString is "unknown", "available", "current" or "forbidden". */
    public OperatorInfo(String operatorAlphaLong, String operatorAlphaShort,
            String operatorNumeric, String stateString) {
        throw new RuntimeException("Stub!");
    }

    public String getOperatorAlphaLong() {
        throw new RuntimeException("Stub!");
    }

    public String getOperatorAlphaShort() {
        throw new RuntimeException("Stub!");
    }

    /** Some modems add a radio suffix, for example "23410+" or "23410 5". */
    public String getOperatorNumeric() {
        throw new RuntimeException("Stub!");
    }

    public State getState() {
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

    public static final Creator<OperatorInfo> CREATOR = null;
}
