package lv.tezaurs.tip.model.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import lv.tezaurs.tip.model.dto.ModelOptionResponse;
import lv.tezaurs.tip.model.service.CommercialModelService;
import lv.tezaurs.tip.model.service.TezaursModelService;
import org.junit.jupiter.api.Test;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ModelControllerTest {
    private final CommercialModelService commercial = mock(CommercialModelService.class);
    private final TezaursModelService tezaurs = mock(TezaursModelService.class);
    private final ModelController controller = new ModelController(commercial, tezaurs);

    @Test
    void listsClusteringModelsFromBothProviders() throws Exception {
        when(commercial.getModelOptions()).thenReturn(List.of(new ModelOptionResponse("gemini-flash-lite", "Gemini Flash-Lite")));
        when(tezaurs.getClusteringModels()).thenReturn(List.of(new ModelOptionResponse("tezaurs-eager", "Artūra modelis (dedzīgais)")));

        MockMvcBuilders.standaloneSetup(controller).build().perform(get("/api/models/cluster"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [
                          {"id": "gemini-flash-lite", "label": "Gemini Flash-Lite"},
                          {"id": "tezaurs-eager", "label": "Artūra modelis (dedzīgais)"}
                        ]
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void listsDefinitionModelsFromBothProviders() throws Exception {
        when(commercial.getModelOptions()).thenReturn(List.of(new ModelOptionResponse("gemini-flash-lite", "Gemini Flash-Lite")));
        when(tezaurs.getDefinitionModels()).thenReturn(List.of(new ModelOptionResponse("tezaurs", "Artūra modelis")));

        MockMvcBuilders.standaloneSetup(controller).build().perform(get("/api/models/define"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [
                          {"id": "gemini-flash-lite", "label": "Gemini Flash-Lite"},
                          {"id": "tezaurs", "label": "Artūra modelis"}
                        ]
                        """, JsonCompareMode.STRICT));
    }
}
