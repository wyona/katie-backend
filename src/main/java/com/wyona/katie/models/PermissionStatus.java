package com.wyona.katie.models;

/**
 *
 */
public enum PermissionStatus {

    IS_PUBLIC,
    PERMISSION_DENIED,
    NOT_SUFFICIENT_PERMISSIONS_TO_READ_ANSWER,
    USER_AUTHORIZED_TO_READ_ANSWER,
    MEMBER_AUTHORIZED_TO_READ_ANSWER,
    UNKNOWN;

    /**
     * @param text Permission status as string, e.g. "IS_PUBLIC"
     * @return permission status as enum, e.g. PermissionStatus.IS_PUBLIC, or PermissionStatus.UNKNOWN when text is null or not a valid permission status
     */
    public static PermissionStatus fromString(String text) {
        if (text != null) {
            for (PermissionStatus ps : PermissionStatus.values()) {
                if (ps.toString().equals(text.trim())) {
                    return ps;
                }
            }
        }
        return UNKNOWN;
    }
}
