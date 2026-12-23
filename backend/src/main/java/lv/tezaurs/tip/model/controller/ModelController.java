package lv.tezaurs.tip.model.controller;

import java.util.List;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.model.dto.ModelOptionResponse;
import lv.tezaurs.tip.model.service.TezaursModelService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/models")
@RequiredArgsConstructor
public class ModelController {
    private final TezaursModelService tezaursModelService;

    @GetMapping("/cluster")
    List<ModelOptionResponse> getClusteringModels() {
        return tezaursModelService.getClusteringModels();
    }

    @GetMapping("/define")
    List<ModelOptionResponse> getDefinitionModels() {
        return tezaursModelService.getDefinitionModels();
    }
}
