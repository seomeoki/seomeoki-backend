package com.seomeoki.report;

// 개인정보 노출과 위험한 명령은 운영 목록에서 먼저 보인다
public enum ReportReason {
    AD, COPYRIGHT, PRIVACY, DANGEROUS_COMMAND, ABUSE, NOT_WORKING, OTHER;

    public boolean urgent() {
        return this == PRIVACY || this == DANGEROUS_COMMAND;
    }
}
