package com.insight.quantlife;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Person identity projection. Historical records and evidence identifiers stay intact. */
final class LifePeople {
    private final Map<String,String> ids=new HashMap<>(),names=new HashMap<>();
    private final Map<String,List<String>> members=new HashMap<>();

    static boolean usable(String name){
        String text=name==null?"":name.trim();
        return !text.isEmpty()&&text.length()<=80
            &&!text.matches("(?:我|我们|你|他|她|用户|本人|对方|某人|路人|店员|服务员|陌生人|(?:我的|一位|一名|某位|那位|这位|该|某|一名)?(?:老师|同学|朋友|同事|导师|领导|同伴|同桌|同伴|指导老师|毕业设计老师|毕设老师))")
            &&!text.matches("[\\p{IsHan}](?:老师|教授|先生|女士|医生)")
            &&!text.matches("(?i).*(?:聊天记录|截图|视频|\\.jpe?g|\\.png|\\.webp|\\.pdf|\\.docx?).*")
            &&!text.matches("(?i)(?:ktv|量化炒股|数据挖掘|.+(?:比赛|竞赛|课程|课堂|培训|餐馆|餐厅|书店|烧烤店|地铁站|公司|协会|小镇))");
    }

    static String identity(String name){
        String clean=name.trim();
        if(clean.matches("[\\p{IsHan}]{2,5}(?:老师|教授|先生|女士|医生)"))
            clean=clean.replaceFirst("(?:老师|教授|先生|女士|医生)$","");
        return LifeKnowledgeIndex.normalize(clean);
    }

    static LifePeople load(SQLiteDatabase db){
        LifePeople people=new LifePeople();
        Map<String,String> representatives=new LinkedHashMap<>();
        Map<String,Map<String,Integer>> counts=new HashMap<>();
        List<String[]> rows=new ArrayList<>();
        try(Cursor row=db.rawQuery("SELECT id,name FROM memory_entities WHERE status='active' AND kind='person' "
            +"ORDER BY CASE WHEN id='ent-self' THEN 0 ELSE 1 END,created_at,id",null)){
            while(row.moveToNext()){
                String id=row.getString(0),name=row.getString(1),key;
                if(id.equals("ent-self")||name.equals("我")||name.equals("本人"))key="@self";
                else if(usable(name))key=identity(name);
                else continue;
                if(key.isEmpty())continue;
                rows.add(new String[]{id,name,key});
                counts.computeIfAbsent(key,k->new HashMap<>()).merge(LifeKnowledgeIndex.normalize(name),1,Integer::sum);
            }
        }
        for(String[] row:rows){
                String id=row[0],name=row[1],key=row[2];
                if(!key.equals("@self")&&counts.get(key).values().stream().anyMatch(n->n>1))key=id;
                String primary=representatives.computeIfAbsent(key,k->id);
                people.ids.put(id,primary);people.names.putIfAbsent(primary,name);
                people.members.computeIfAbsent(primary,k->new ArrayList<>()).add(id);
        }
        return people;
    }

    String id(String raw){return ids.getOrDefault(raw,"");}
    String name(String id){return names.getOrDefault(id,"");}
    List<String> members(String id){return members.getOrDefault(id,java.util.Collections.singletonList(id));}
}
