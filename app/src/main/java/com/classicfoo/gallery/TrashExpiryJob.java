package com.classicfoo.gallery;
import android.app.job.*;
import android.content.*;
public final class TrashExpiryJob extends JobService {
    static final int ID=38109;
    static void schedule(Context c){
        JobScheduler s=c.getSystemService(JobScheduler.class);
        if(s==null)return;
        if(s.getPendingJob(ID)==null){
            JobInfo job=new JobInfo.Builder(ID,new ComponentName(c,TrashExpiryJob.class)).setPeriodic(12L*60*60*1000).setPersisted(true).build();
            s.schedule(job);
        }
    }
    @Override public boolean onStartJob(JobParameters params){new Thread(()->{LocalTrash.expire(this);jobFinished(params,false);},"gallery-trash-expiry").start();return true;}
    @Override public boolean onStopJob(JobParameters params){return true;}
}
