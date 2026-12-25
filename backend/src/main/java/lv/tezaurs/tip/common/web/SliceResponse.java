package lv.tezaurs.tip.common.web;

import java.util.List;
import org.springframework.data.domain.Slice;

// One page of a "show more" list: its items and whether another page follows.
public record SliceResponse<T>(List<T> items, boolean hasNext) {

    public static <T> SliceResponse<T> from(Slice<T> slice) {
        return new SliceResponse<>(slice.getContent(), slice.hasNext());
    }

    public static <T> SliceResponse<T> empty() {
        return new SliceResponse<>(List.of(), false);
    }
}
