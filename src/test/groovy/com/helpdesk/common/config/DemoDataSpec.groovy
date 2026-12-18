package com.helpdesk.common.config

import org.flywaydb.core.Flyway
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import spock.lang.Specification

class DemoDataSpec extends Specification {

    private static final String SCRIPT = 'db/demo/V1000__demo_data.sql'

    private static String script() {
        DemoDataSpec.classLoader.getResourceAsStream(SCRIPT).getText('UTF-8')
    }

    def "хеши демо-учеток соответствуют демо-паролю"() {
        given:
        def hashes = (script() =~ /\$2[aby]\$10\$[.\/A-Za-z0-9]{53}/).collect { it }.unique()
        def encoder = new BCryptPasswordEncoder()

        expect:
        !hashes.isEmpty()
        hashes.every { encoder.matches('Demo2026', it) }
    }

    def "скрипт не содержит открытого пароля и процедурных блоков"() {
        given:
        def sql = script()

        expect:
        !sql.contains('Demo2026')
        sql.contains('INSERT INTO users')
        sql.contains('ON CONFLICT DO NOTHING')
        !sql.contains('DO $$')
    }

    def "каталог демо-данных добавляется к locations без дублей"() {
        expect:
        new DemoDataFlywayCustomizer(base).locations() == ['classpath:db/migration', 'classpath:db/demo']

        where:
        base << [['classpath:db/migration'], ['classpath:db/migration', 'classpath:db/demo']]
    }

    def "customize задает Flyway два каталога"() {
        given:
        def configuration = Flyway.configure()

        when:
        new DemoDataFlywayCustomizer(['classpath:db/migration']).customize(configuration)

        then:
        configuration.locations.length == 2
    }
}
