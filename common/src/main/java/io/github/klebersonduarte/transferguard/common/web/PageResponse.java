package io.github.klebersonduarte.transferguard.common.web;

import java.util.List;
import java.util.function.Function;

public record PageResponse<T>(
    List<T> content, int page, int size, long totalElements, long totalPages) {

  public static <T> PageResponse<T> of(List<T> content, int page, int size, long total) {
    return new PageResponse<>(content, page, size, total, Math.ceilDiv(total, size));
  }

  public <R> PageResponse<R> map(Function<T, R> mapper) {
    return new PageResponse<>(
        content.stream().map(mapper).toList(), page, size, totalElements, totalPages);
  }
}
