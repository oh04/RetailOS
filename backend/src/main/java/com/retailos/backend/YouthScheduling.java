package com.retailos.backend;

import java.time.*;
import java.util.*;

// Conservative nonexempt retail rules: weekdays treated as school days year-round.
// https://www.dir.ca.gov/dlse/ChildLaborLawPamphlet.pdf
// No school/permit exemptions or extended summer/evening hours are assumed.
public final class YouthScheduling {
    private YouthScheduling(){}
    public static int age(SchedulingSetup.Person person,LocalDate date){return person.birthday()==null?-1:Period.between(person.birthday(),date).getYears();}
    public static boolean weekday(LocalDate date){return date.getDayOfWeek().getValue()<=5;}
    public static int maximum(SchedulingSetup.Person p,LocalDate date){int age=age(p,date);if(age<14)return 0;return age<18&&weekday(date)?age<16?180:210:480;}
    public static int minimum(SchedulingSetup.Person p,LocalDate date){return age(p,date)<18&&weekday(date)?maximum(p,date):240;}
    public static int weekMaximum(SchedulingSetup.Person p,LocalDate week){return age(p,week)<16?1080:2400;}
    public static LocalTime earliest(SchedulingSetup.Person p,LocalDate date){int age=age(p,date);LocalTime base=age<16?LocalTime.of(7,0):age<18?LocalTime.of(5,0):LocalTime.MIN;return age<18&&weekday(date)&&p.schoolEnds().isAfter(base)?p.schoolEnds():base;}
    public static LocalTime latest(SchedulingSetup.Person p,LocalDate date){int age=age(p,date);return age<16?LocalTime.of(19,0):age<18?LocalTime.of(22,0):LocalTime.MAX;}
    public static List<String> errors(SchedulingSetup.Person p,Instant start,Instant end,long paid,ZoneId zone){
        var date=start.atZone(zone).toLocalDate();int age=age(p,date);var result=new ArrayList<String>();
        if(age<0||p.birthday()==null||!p.birthday().isBefore(date)){result.add("Birthday required in the account owner's Settings before scheduling");return result;}
        if(age<14){result.add("Retail scheduling is supported only for ages 14 and older");return result;}
        if(age<18&&(p.workPermitUntil()==null||p.workPermitUntil().isBefore(date)))result.add("A supervisor must verify a valid work permit covering this date before scheduling a minor");
        if(paid<minimum(p,date))result.add(age<18&&weekday(date)?"Minor weekday shifts must use the permitted 3 / 3½ hour length":"Shifts must contain at least 4 paid hours");
        if(paid>maximum(p,date))result.add("Age-based daily limit exceeded (3h ages 14–15 / 3½h ages 16–17 on weekdays, 8h weekends)");
        if(age<18&&(start.atZone(zone).toLocalTime().isBefore(earliest(p,date))||end.atZone(zone).toLocalTime().isAfter(latest(p,date))))result.add("Minor shift is outside permitted hours or overlaps school (weekdays are treated as school days)");
        return result;
    }
}
