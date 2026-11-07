package com.retailos.backend;

import java.time.*;
import java.util.*;

/** Adult nonexempt retail planning rules. No meal waivers or on-duty meals are assumed.
 * Sources: https://www.dir.ca.gov/dlse/FAQ_MealPeriods.htm
 * https://www.dir.ca.gov/dlse/FAQ_RestPeriods.htm */
public final class CaliforniaBreaks {
    private CaliforniaBreaks() {}
    public record Pause(String kind,Instant startsAt,Instant endsAt) {
        public int minutes() { return (int)Duration.between(startsAt,endsAt).toMinutes(); }
    }
    public static List<Pause> plan(Instant start,Instant end) {
        long span=Duration.between(start,end).toMinutes();
        int meals=span>630?2:span>300?1:0;
        long work=span-meals*30L;
        int rests=restCount(work);
        List<Pause> result=new ArrayList<>();
        if(meals>0)result.add(new Pause("MEAL",start.plusSeconds(240*60),start.plusSeconds(270*60)));
        if(meals>1)result.add(new Pause("MEAL",start.plusSeconds(540*60),start.plusSeconds(570*60)));
        for(int i=0;i<rests;i++) {
            long middle=Math.round((double)span*(i+0.5)/rests/5)*5;
            if(meals==1&&rests==1)middle=120;
            if(meals==1&&rests==2)middle=i==0?120:span-120;
            if(meals==2&&rests==3)middle=120+i*240L;
            Instant at=start.plusSeconds(middle*60);
            for(var pause:result)if(!at.plusSeconds(600).isBefore(pause.startsAt())&&at.isBefore(pause.endsAt()))at=pause.endsAt().plusSeconds(1800);
            if(!at.isAfter(start)||!at.plusSeconds(600).isBefore(end))at=start.plusSeconds(Math.max(5,span-20)*60);
            result.add(new Pause("REST",at,at.plusSeconds(600)));
        }
        result.sort(Comparator.comparing(Pause::startsAt));return result;
    }
    public static int restCount(long workMinutes) {
        if(workMinutes<210)return 0;
        if(workMinutes<=360)return 1;
        if(workMinutes<=600)return 2;
        if(workMinutes<=840)return 3;
        return (int)Math.ceil((workMinutes-120)/240.0);
    }
    public static long workMinutes(Instant start,Instant end,List<Pause> pauses) {
        return Duration.between(start,end).toMinutes()-pauses.stream().filter(p->p.kind().equals("MEAL")).mapToLong(Pause::minutes).sum();
    }
    public static List<String> errors(Instant start,Instant end,List<Pause> pauses) {
        List<String> errors=new ArrayList<>();
        long work=workMinutes(start,end,pauses);
        var ordered=pauses.stream().sorted(Comparator.comparing(Pause::startsAt)).toList();
        Instant previous=start;
        for(var pause:ordered) {
            if(pause.startsAt().isBefore(start)||pause.endsAt().isAfter(end)||!pause.endsAt().isAfter(pause.startsAt())||pause.startsAt().isBefore(previous))errors.add("Breaks must be inside the shift and cannot overlap");
            if(pause.kind().equals("REST")&&pause.minutes()<10)errors.add("Paid rest periods must be at least 10 minutes");
            if(pause.kind().equals("MEAL")&&pause.minutes()<30)errors.add("Meal periods must be at least 30 minutes");
            previous=pause.endsAt();
        }
        for(var pause:ordered)if(pause.kind().equals("REST")){
            if(pause.startsAt().isBefore(start.plusSeconds(1800))||pause.endsAt().isAfter(end.minusSeconds(1800)))errors.add("Plan rest breaks away from shift edges");
            for(var meal:ordered)if(meal.kind().equals("MEAL")&&(pause.endsAt().equals(meal.startsAt())||pause.startsAt().equals(meal.endsAt())))errors.add("Rest breaks must not be combined with meals");
        }
        var meals=ordered.stream().filter(p->p.kind().equals("MEAL")).toList();
        // Conservative planning: shifts spanning over five hours always include a meal.
        if(Duration.between(start,end).toMinutes()>300&&(meals.isEmpty()||meals.getFirst().startsAt().isAfter(start.plusSeconds(300*60))))errors.add("A 30-minute meal must begin by the end of hour five; no waiver is assumed");
        if(work>600&&(meals.size()<2||meals.get(1).startsAt().isAfter(start.plusSeconds(600*60))))errors.add("A second 30-minute meal must begin by the end of hour ten");
        if(ordered.stream().filter(p->p.kind().equals("REST")).count()<restCount(work))errors.add("Not enough paid 10-minute rest periods for daily work time");
        return errors.stream().distinct().toList();
    }
}
