package com.itemreport.app.export;

import java.util.ArrayList;

public final class ReportData {
    public String title = "";
    public String prefix = "";
    public String created = "";
    public String generated = "";
    /** Number of different items; {@link #items} can hold an item several times. */
    public int itemCount = 0;
    public final ArrayList<ExportItem> items = new ArrayList<>();
}
