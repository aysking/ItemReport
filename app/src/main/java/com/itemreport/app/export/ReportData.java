package com.itemreport.app.export;

import java.util.ArrayList;

public final class ReportData {
    public String title = "";
    /** Optional line under the title, such as a company or site name. */
    public String subtitle = "";
    public String prefix = "";
    /** Fields in display order. Hidden ones are skipped. */
    public ArrayList<Field> fields = Field.defaults();
    public String created = "";
    public String generated = "";
    /** Number of different items; {@link #items} can hold an item several times. */
    public int itemCount = 0;
    public final ArrayList<ExportItem> items = new ArrayList<>();

    public boolean shows(String key) {
        for (Field f : fields) if (f.key.equals(key)) return f.visible;
        return false;
    }
}
