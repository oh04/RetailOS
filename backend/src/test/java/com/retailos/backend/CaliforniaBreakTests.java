package com.retailos.backend;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class CaliforniaBreakTests {
    @Test void plansBoundaryLengthsWithoutWaivers(){
        Instant start=Instant.parse("2030-06-03T16:00:00Z");
        for(int minutes:new int[]{120,209,210,240,300,301,330,360,390,391,480,510,630,631,720}){
            var end=start.plusSeconds(minutes*60L);var plan=CaliforniaBreaks.plan(start,end);
            assertTrue(CaliforniaBreaks.errors(start,end,plan).isEmpty(),"Invalid plan at "+minutes+" minutes");
            if(minutes>300)assertTrue(plan.stream().anyMatch(p->p.kind().equals("MEAL")&&p.minutes()>=30&&!p.startsAt().isAfter(start.plusSeconds(300*60))));
        }
        assertEquals(0,CaliforniaBreaks.restCount(209));assertEquals(1,CaliforniaBreaks.restCount(210));assertEquals(1,CaliforniaBreaks.restCount(360));assertEquals(2,CaliforniaBreaks.restCount(361));assertEquals(3,CaliforniaBreaks.restCount(601));
    }
    @Test void rejectsMissingLateAndOverlappingBreaks(){
        Instant start=Instant.parse("2030-06-03T16:00:00Z"),end=start.plusSeconds(8*3600);
        assertFalse(CaliforniaBreaks.errors(start,end,List.of()).isEmpty());
        var late=List.of(new CaliforniaBreaks.Pause("MEAL",start.plusSeconds(6*3600),start.plusSeconds(6*3600+1800)));
        assertTrue(CaliforniaBreaks.errors(start,end,late).stream().anyMatch(s->s.contains("hour five")));
        var overlap=new ArrayList<>(CaliforniaBreaks.plan(start,end));overlap.add(overlap.getFirst());
        assertTrue(CaliforniaBreaks.errors(start,end,overlap).stream().anyMatch(s->s.contains("overlap")));
    }
}
