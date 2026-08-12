package com.invenlogic.workshopmis.exception;

public class JcNumberNotFoundException extends RuntimeException {

    private final String jcNumber;

    public JcNumberNotFoundException(String jcNumber) {
        super("Job Card not found with JC Number: " + jcNumber);
        this.jcNumber = jcNumber;
    }

    public String getJcNumber() {
        return jcNumber;
    }
}