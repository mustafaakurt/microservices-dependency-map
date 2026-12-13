package com.depmap.api;

import com.depmap.api.dto.TeamView;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Ekipler ve servisleri. */
@RestController
@RequestMapping("/api/v1")
public class TeamController {

    private final AnalysisService analysis;

    public TeamController(AnalysisService analysis) {
        this.analysis = analysis;
    }

    @GetMapping("/teams")
    public List<TeamView> teams(@RequestParam(required = false) String team) {
        return analysis.teams(team);
    }
}
