package com.paperx.graph;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/knowledge-bases")
public class GraphController {

    private final GraphService service;

    @Autowired
    public GraphController(GraphService service) {
        this.service = service;
    }

    @GetMapping("/{kbId}/graphs/paper-relations")
    public GraphResponse getPaperRelations(@PathVariable Long kbId, org.springframework.security.core.Authentication authentication) {
        return service.getOrGeneratePaperRelations(kbId, authentication.getName());
    }
}
