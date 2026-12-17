package local.yueban.independent;

import android.os.Handler;
import android.os.Looper;
import android.view.View;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Function;

/** 44's quick input timing, scoped to one wide poster search dialog. */
final class PosterSearchTask {
    private static final int QUICK_INPUT_PAUSE_MS = 180;
    private final GameCenterUi.Search search;
    private final ExecutorService worker;
    private final Function<String,List<GameCenterUi.Entry>> find;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable deferred = this::start;
    private Future<?> running;
    private int requestId;
    private boolean pending;
    private View focusFrom;
    private int selection = -1;

    PosterSearchTask(GameCenterUi.Search search, ExecutorService worker,
                     Function<String,List<GameCenterUi.Entry>> find) {
        this.search = search;
        this.worker = worker;
        this.find = find;
        search.panel.setOnDismissListener(dialog -> cancel());
    }

    private void cancel() {
        requestId++;
        main.removeCallbacks(deferred);
        if (running != null) running.cancel(true);
        running = null;
        pending = false;
        selection = -1;
        focusFrom = null;
    }

    void changed(String value) {
        boolean alreadyWaiting = pending && search.shown.isEmpty();
        cancel();
        if (value.trim().isEmpty()) {
            search.display(List.of(),"输入游戏名称开始搜索");
            return;
        }
        pending = true;
        if (!alreadyWaiting) search.display(List.of(),"正在搜索…");
        main.postDelayed(deferred, QUICK_INPUT_PAUSE_MS);
    }

    void refreshFavorite() {
        cancel();
        selection = search.grid.getSelectedItemPosition();
        pending = true;
        start();
    }

    boolean submitPending() {
        if (!pending) return false;
        focusFrom = search.panel.getCurrentFocus();
        main.removeCallbacks(deferred);
        if (running == null) start();
        return true;
    }

    private void start() {
        if (!pending || !search.panel.isShowing() || worker.isShutdown()) return;
        final int ticket = requestId;
        final String term = search.query.getText().toString();
        try {
            running = worker.submit(() -> {
                List<GameCenterUi.Entry> entries = find.apply(term);
                if (!Thread.currentThread().isInterrupted())
                    main.post(() -> publish(ticket, entries));
            });
        } catch (RejectedExecutionException closed) {
            cancel();
        }
    }

    private void publish(int ticket, List<GameCenterUi.Entry> entries) {
        if (ticket != requestId || !search.panel.isShowing() || worker.isShutdown()) return;
        boolean transfer = focusFrom != null && focusFrom == search.panel.getCurrentFocus();
        int row = selection < 0 ? -1 : search.grid.getSelectedItemPosition();
        running = null;
        pending = false;
        selection = -1;
        focusFrom = null;
        search.display(entries,"没有找到匹配的游戏");
        if (row >= 0 && !entries.isEmpty()) search.grid.setSelection(Math.min(row, entries.size()-1));
        if (transfer) search.focusResult();
    }
}
