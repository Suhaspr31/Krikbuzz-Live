package com.krikbuzz.live.match;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/matches")
public class MatchController {
    private final MatchReadService reads;
    private final MatchScoringService scoring;
    public MatchController(MatchReadService reads,MatchScoringService scoring){this.reads=reads;this.scoring=scoring;}
    @GetMapping public List<MatchReadService.MatchSummary> list(){return reads.list();}
    @GetMapping("/{id}") public MatchReadService.MatchSummary get(@PathVariable String id){return reads.get(id);}
    @GetMapping("/{id}/balls") public MatchReadService.BallPage balls(@PathVariable String id,@RequestParam(defaultValue="0") long since,@RequestParam(defaultValue="250") int limit){
        if(since<0||limit<1||limit>1000) throw new IllegalArgumentException("since must be nonnegative and limit must be between 1 and 1000");
        return reads.balls(id,since,limit);
    }
    @PostMapping("/{id}/simulate") @ResponseStatus(HttpStatus.OK)
    public MatchScoringService.BallView simulate(@PathVariable String id){return scoring.simulate(id,false).orElseThrow();}
    @ExceptionHandler(MatchScoringService.MatchNotFoundException.class) @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse notFound(RuntimeException error){return new ErrorResponse(error.getMessage());}
    @ExceptionHandler(IllegalArgumentException.class) @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse badRequest(IllegalArgumentException error){return new ErrorResponse(error.getMessage());}
    public record ErrorResponse(String error) { }
}
