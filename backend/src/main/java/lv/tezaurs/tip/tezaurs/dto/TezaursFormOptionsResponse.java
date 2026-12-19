package lv.tezaurs.tip.tezaurs.dto;

import java.util.List;

public record TezaursFormOptionsResponse(
        List<Option> lexemeRoles,
        List<ParadigmOption> paradigms) {

    public record Option(Integer id, String code, String label) {
    }

    public record ParadigmOption(Integer id, String code, String label, Integer stems) {
    }
}
