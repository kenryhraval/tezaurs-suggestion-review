package lv.tezaurs.tip.common.error;

/** The error body: the message the frontend shows. The kind of error is the HTTP status. */
public record ApiError(String message) {
}
