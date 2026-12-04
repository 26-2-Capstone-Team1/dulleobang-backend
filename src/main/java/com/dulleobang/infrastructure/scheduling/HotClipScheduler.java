package com.dulleobang.infrastructure.scheduling;

import com.dulleobang.hotclip.service.HotClipProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "dulleobang.hotclips.enabled", havingValue = "true")
public class HotClipScheduler {
  private final HotClipProcessor clips;

  public HotClipScheduler(HotClipProcessor clips) {
    this.clips = clips;
  }

  @Bean
  ThreadPoolTaskScheduler taskScheduler() {
    return scheduler("job-maintenance-");
  }

  @Bean
  ThreadPoolTaskScheduler hotClipTaskScheduler() {
    return scheduler("hot-clips-");
  }

  @Scheduled(fixedDelay = 2_000, scheduler = "hotClipTaskScheduler")
  public void run() {
    clips.runNext();
  }

  private static ThreadPoolTaskScheduler scheduler(String prefix) {
    var scheduler = new ThreadPoolTaskScheduler();
    scheduler.setThreadNamePrefix(prefix);
    return scheduler;
  }
}
