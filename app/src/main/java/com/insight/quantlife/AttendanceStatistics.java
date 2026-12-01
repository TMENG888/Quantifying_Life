package com.insight.quantlife;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONObject;

/** Read-only attendance facts: no body loading, semantic retrieval, or model arithmetic. */
public final class AttendanceStatistics {
    private AttendanceStatistics(){}
    public static JSONObject query(SQLiteDatabase db,JSONObject p)throws Exception{
        String start=p.getString("start"),end=p.getString("end");
        if(!start.matches("\\d{4}-\\d{2}-\\d{2}")||!end.matches("\\d{4}-\\d{2}-\\d{2}")||LocalDate.parse(start).isAfter(LocalDate.parse(end)))throw new Exception("统计日期无效");
        JSONArray dates=new JSONArray();
        // The authoritative date/type columns are updated with each save and delete.
        // Historical shifts are assigned to their start date, matching the attendance calendar.
        try(Cursor c=db.rawQuery("SELECT DISTINCT date FROM records WHERE type='work' AND date>=? AND date<=? ORDER BY date",new String[]{start,end})){
            while(c.moveToNext())dates.put(c.getString(0));
        }
        return new JSONObject().put("start",start).put("end",end).put("dates",dates).put("dayCount",dates.length());
    }
}
