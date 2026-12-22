package com.krikbuzz.live.scoring;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CricketScoringEngineTest {
    private final CricketScoringEngine engine = new CricketScoringEngine();
    private ScoreState start(){return new ScoreState(0,(short)0,0,(short)0,(short)1,(short)2);}
    @Test void scoresBatRunsAndRotatesOnOddRuns(){
        var one=engine.apply(start(),DeliveryOutcome.bat((short)1),false,0);
        assertEquals(1,one.state().runs()); assertEquals(1,one.state().legalBalls());
        assertEquals(1,one.state().strikerSlot()); assertEquals(0,one.state().nonStrikerSlot());
        assertEquals(4,engine.apply(start(),DeliveryOutcome.bat((short)4),false,0).state().runs());
        assertEquals(6,engine.apply(start(),DeliveryOutcome.bat((short)6),false,0).state().runs());
    }
    @Test void wideAndNoBallDoNotAdvanceLegalBallAndExtrasRotateOnlyCompletedRuns(){
        var wide=engine.apply(start(),DeliveryOutcome.wide((short)1),false,0);
        var noBall=engine.apply(start(),DeliveryOutcome.noBall((short)1,(short)0),false,0);
        assertEquals(0,wide.state().legalBalls()); assertEquals(0,wide.state().strikerSlot());
        assertEquals(0,noBall.state().legalBalls()); assertEquals(1,noBall.state().runs());
    }
    @Test void byesAndLegByesAreTeamRunsAndOddRunsRotateStrike(){
        var bye=engine.apply(start(),new DeliveryOutcome((short)0,(short)0,(short)0,(short)1,(short)0,(short)0,null,null),false,0);
        var legBye=engine.apply(start(),new DeliveryOutcome((short)0,(short)0,(short)0,(short)0,(short)2,(short)0,null,null),false,0);
        assertEquals(1,bye.state().runs()); assertEquals(1,bye.state().strikerSlot());
        assertEquals(2,legBye.state().runs()); assertEquals(0,legBye.state().strikerSlot());
    }
    @Test void wicketReplacesDismissedBatterAndCompletesAtTen(){
        var wicket=engine.apply(start(),DeliveryOutcome.wicket(DismissalType.BOWLED,BatterPosition.STRIKER),false,0);
        assertEquals(1,wicket.state().wickets()); assertEquals(2,wicket.state().strikerSlot());
        assertTrue(engine.apply(new ScoreState(0,(short)9,10,(short)0,(short)1,(short)10),DeliveryOutcome.wicket(DismissalType.CAUGHT,BatterPosition.NON_STRIKER),false,0).inningsComplete());
    }
    @Test void overCompletesAfterSixLegalBallsAndChaseCompletesAtTarget(){
        var over=engine.apply(new ScoreState(4,(short)0,5,(short)0,(short)1,(short)2),DeliveryOutcome.bat((short)0),false,0);
        assertEquals(6,over.state().legalBalls()); assertEquals(1,over.state().strikerSlot());
        assertTrue(engine.apply(new ScoreState(9,(short)0,10,(short)0,(short)1,(short)2),DeliveryOutcome.bat((short)2),true,11).chaseComplete());
    }
}
