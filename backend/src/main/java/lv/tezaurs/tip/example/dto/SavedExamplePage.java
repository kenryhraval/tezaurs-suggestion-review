package lv.tezaurs.tip.example.dto;

import java.util.List;

public record SavedExamplePage(List<ExampleResponse> items, int page, int totalPages, long total, long approvedTotal) {
}
