package com.paperx.graph;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class GraphController {

    private final GraphService service;

    @Autowired
    public GraphController(GraphService service) {
        this.service = service;
    }

    @GetMapping("/knowledge-bases/{kbId}/graphs/paper-relations")
    public GraphResponse getPaperRelations(@PathVariable Long kbId, Authentication authentication) {
        return service.getOrGeneratePaperRelations(kbId, authentication.getName());
    }

    @GetMapping("/knowledge-bases/{kbId}/graphs/topic-clusters")
    public GraphResponse getTopicClusters(@PathVariable Long kbId, Authentication authentication) {
        return service.getOrGenerateTopicClusters(kbId, authentication.getName());
    }

    @GetMapping("/knowledge-bases/{kbId}/graphs/method-task-dataset")
    public GraphResponse getMethodTaskDataset(@PathVariable Long kbId, Authentication authentication) {
        return service.getOrGenerateMethodTaskDataset(kbId, authentication.getName());
    }

    @GetMapping("/graphs/nodes/{nodeId}")
    public GraphNodeDetail getGraphNode(@PathVariable Long nodeId, Authentication authentication) {
        return service.getNodeDetail(nodeId, authentication.getName());
    }
}