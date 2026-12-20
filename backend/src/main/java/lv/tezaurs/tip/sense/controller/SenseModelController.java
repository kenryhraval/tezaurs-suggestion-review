package lv.tezaurs.tip.sense.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.common.web.ProxyUsernameResolver;
import lv.tezaurs.tip.sense.dto.ClusterSensesRequest;
import lv.tezaurs.tip.sense.dto.GenerateDefinitionRequest;
import lv.tezaurs.tip.sense.dto.SenseResponse;
import lv.tezaurs.tip.sense.service.SenseClusteringService;
import lv.tezaurs.tip.sense.service.SenseDefinitionService;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reviews/{reviewId}/senses")
@RequiredArgsConstructor
public class SenseModelController {
    private final SenseClusteringService senseClusteringService;
    private final SenseDefinitionService senseDefinitionService;
    private final ProxyUsernameResolver proxyUsernameResolver;

    @PostMapping("/cluster")
    List<SenseResponse> clusterExamples(
            @PathVariable UUID reviewId,
            @Valid @RequestBody ClusterSensesRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return senseClusteringService.clusterExamples(reviewId, request, username);
    }

    @PostMapping("/{senseId}/definition")
    SenseResponse generateSenseDefinition(
            @PathVariable UUID reviewId,
            @PathVariable UUID senseId,
            @Valid @RequestBody GenerateDefinitionRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return senseDefinitionService.generateSenseDefinition(reviewId, senseId, request, username);
    }
}
