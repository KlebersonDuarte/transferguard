package io.github.klebersonduarte.transferguard.accounts.web;

import java.util.List;

public record PageResponse<T>(
    List<T> content, int page, int size, long totalElements, long totalPages) {

  public static <T> PageResponse<T> of(List<T> content, int page, int size, long total) {
    return new PageResponse<>(content, page, size, total, Math.ceilDiv(total, size));
  }
}
