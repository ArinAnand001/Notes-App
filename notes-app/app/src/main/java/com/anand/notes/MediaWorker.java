package com.anand.notes;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/** Background job that empties the media upload/delete queue once the phone is online. */
public class MediaWorker extends Worker {
    public MediaWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        try {
            return MediaSync.process(getApplicationContext()) ? Result.success() : Result.retry();
        } catch (Exception e) {
            return getRunAttemptCount() < 10 ? Result.retry() : Result.failure();
        }
    }
}
