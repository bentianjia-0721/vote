package com.github.bentianjia.vote.util;

public final class VoteException extends IllegalArgumentException {
    private final String key;
    private final Object[] replacements;

    public VoteException(String key, Object... replacements) {
        super(key);
        this.key = key;
        this.replacements = replacements;
    }

    public String key() {
        return key;
    }

    public Object[] replacements() {
        return replacements;
    }
}
