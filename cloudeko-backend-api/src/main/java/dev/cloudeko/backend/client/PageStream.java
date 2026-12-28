package dev.cloudeko.backend.client;

import io.vertx.core.Context;
import io.vertx.core.Future;

class PageStream<M> extends BackendStream<M, PageStream<M>> {

  private static final int PAGE_SIZE = 200;

  private final RecordQuery<M> query;
  private String pageToken = "";
  private boolean isPaused;
  private boolean isReading;

  PageStream(Context context, RecordQuery<M> query) {
    super(context);
    this.query = query;
  }

  @Override
  void startSource() {
    readPage();
  }

  @Override
  void pauseSource() {
    isPaused = true;
  }

  @Override
  void resumeSource() {
    isPaused = false;
    readPage();
  }

  private void readPage() {
    if (isPaused || isReading) {
      return;
    }
    isReading = true;
    query.page(PAGE_SIZE, pageToken).onComplete(page -> context.execute(page, this::handlePage), failure -> end(Future
        .failedFuture(failure)));
  }

  private void handlePage(RecordPage<M> page) {
    pageToken = page.nextToken();
    write(page.records());
    if (pageToken.isEmpty()) {
      end(Future.succeededFuture());
    } else {
      isReading = false;
      readPage();
    }
  }
}
