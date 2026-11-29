package lv.tezaurs.tip.model.controller;

import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.model.dto.ModelOptionResponse;
import lv.tezaurs.tip.model.service.CommercialModelService;
import lv.tezaurs.tip.model.service.TezaursModelService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/models")
@RequiredArgsConstructor
public class ModelController {
    private final CommercialModelService commercialModelService;
    private final TezaursModelService tezaursModelService;

    @GetMapping("/cluster")
    List<ModelOptionResponse> getClusteringModels() {
        var options = new ArrayList<>(commercialModelService.getModelOptions());
        options.addAll(tezaursModelService.getClusteringModels());
        return options;
    }

    @GetMapping("/define")
    List<ModelOptionResponse> getDefinitionModels() {
        var options = new ArrayList<>(commercialModelService.getModelOptions());
        options.addAll(tezaursModelService.getDefinitionModels());
        return options;
    }
}
