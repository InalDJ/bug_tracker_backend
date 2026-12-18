package com.helpdesk.common.config

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import spock.lang.Specification

class LoggingDiscardPolicySpec extends Specification {

	def "отклоненная задача отбрасывается без исключения"() {
		given:
		def pool = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue())

		when:
		new LoggingDiscardPolicy().rejectedExecution({} as Runnable, pool)

		then:
		noExceptionThrown()

		cleanup:
		pool.shutdown()
	}
}
