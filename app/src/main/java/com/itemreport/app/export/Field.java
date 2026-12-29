package com.itemreport.app.export;

import java.util.ArrayList;

/** One piece of item information that can be shown, hidden, renamed or moved in a report. */
public final class Field {
    public static final String UID = "uid";
    public static final String PHOTO = "photo";
    public static final String QR = "qr";
    public static final String NAME = "name";
    public static final String DESCRIPTION = "description";
    public static final String AREA = "area";
    public static final String QUANTITY = "quantity";
    public static final String DIMENSIONS = "dimensions";
    public static final String WEIGHT = "weight";
    public static final String STORAGE = "storage";
    public static final String CONDITION = "condition";
    public static final String CONDITION_AT = "conditionAt";
    public static final String PHOTO_TAKEN = "photoTaken";
    public static final String PHOTO_NO = "photoNo";

    private static final String[][] DEFAULTS = {
            {UID, "ID"}, {PHOTO, "Photo"}, {QR, "QR code"}, {NAME, "Item name"},
            {DESCRIPTION, "Short description"}, {AREA, "Area used in"}, {QUANTITY, "Quantity"},
            {DIMENSIONS, "Dimensions"}, {WEIGHT, "Weight"}, {STORAGE, "Storage"},
            {CONDITION, "Condition"}, {CONDITION_AT, "Condition as of"},
            {PHOTO_TAKEN, "Photo taken"}, {PHOTO_NO, "Photo no."}
    };

    public final String key;
    public String label;
    public boolean visible = true;

    public Field(String key, String label) {
        this.key = key;
        this.label = label;
    }

    /** True when the user gave this field another name. */
    public boolean renamed() {
        return !label.equals(defaultLabel(key));
    }

    public static String defaultLabel(String key) {
        for (String[] d : DEFAULTS) if (d[0].equals(key)) return d[1];
        return key;
    }

    public static ArrayList<Field> defaults() {
        ArrayList<Field> out = new ArrayList<>();
        for (String[] d : DEFAULTS) out.add(new Field(d[0], d[1]));
        return out;
    }
}
