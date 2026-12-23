package lv.tezaurs.tip.model.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import lv.tezaurs.tip.model.dto.ModelOptionResponse;
import lv.tezaurs.tip.model.service.TezaursModelService;
import org.junit.jupiter.api.Test;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ModelControllerTest {
    private final TezaursModelService tezaurs = mock(TezaursModelService.class);
    private final ModelController controller = new ModelController(tezaurs);

    @Test
    void listsClusteringModels() throws Exception {
        when(tezaurs.getClusteringModels()).thenReturn(List.of(new ModelOptionResponse("lv-senses-v1", "lv-senses-v1")));

        MockMvcBuilders.standaloneSetup(controller).build().perform(get("/api/models/cluster"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [
                          {"id": "lv-senses-v1", "label": "lv-senses-v1"}
                        ]
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void listsDefinitionModels() throws Exception {
        when(tezaurs.getDefinitionModels()).thenReturn(List.of(new ModelOptionResponse("tezdef-v1", "tezdef-v1")));

        MockMvcBuilders.standaloneSetup(controller).build().perform(get("/api/models/define"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [
                          {"id": "tezdef-v1", "label": "tezdef-v1"}
                        ]
                        """, JsonCompareMode.STRICT));
    }
}
