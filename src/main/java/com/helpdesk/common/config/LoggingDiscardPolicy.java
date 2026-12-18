package com.helpdesk.common.config;

import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadPoolExecutor;
import lombok.extern.slf4j.Slf4j;

/** Задача уведомления сверх очереди отбрасывается: исключение после коммита исказило бы ответ клиенту. */
@Slf4j
public class LoggingDiscardPolicy implements RejectedExecutionHandler {

	@Override
	public void rejectedExecution(Runnable task, ThreadPoolExecutor executor) {
		log.error("Очередь уведомлений переполнена; уведомление пропущено (в очереди {})", executor.getQueue().size());
	}
}
