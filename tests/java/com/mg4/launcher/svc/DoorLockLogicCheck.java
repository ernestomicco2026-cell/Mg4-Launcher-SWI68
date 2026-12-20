// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/** Controllo delle transizioni di blocco/sblocco e della deduplicazione. */
public final class DoorLockLogicCheck {
    private DoorLockLogicCheck() {}

    private static void eq(Object want, Object got, String what) {
        if (!java.util.Objects.equals(want, got)) throw new AssertionError(what + ": atteso " + want + ", ottenuto " + got);
    }

    public static void main(String[] args) {
        DoorLockLogic logic = new DoorLockLogic();
        eq(DoorLockLogic.Event.NONE, logic.update(0), "prima lettura sbloccata");
        eq(DoorLockLogic.UNLOCKED, logic.state(), "stato sbloccato");
        eq(DoorLockLogic.Event.NONE, logic.update(0), "ripetuta sbloccata");
        eq(DoorLockLogic.Event.LOCKED, logic.update(1), "blocco");
        eq(DoorLockLogic.Event.NONE, logic.update(1), "blocco ripetuto");
        eq(DoorLockLogic.Event.NONE, logic.update(99), "valore fuori scala ignorato");
        eq(DoorLockLogic.LOCKED, logic.state(), "stato resta bloccato");
        eq(DoorLockLogic.Event.UNLOCKED, logic.update(0), "sblocco");
        eq(DoorLockLogic.Event.LOCKED, logic.update(3), "blocco con valore 3");
        eq(DoorLockLogic.Event.NONE, logic.update(7), "7 sconosciuto ignorato");
        eq(DoorLockLogic.LOCKED, logic.state(), "stato resta bloccato dopo 7");
        logic.reset();
        eq(DoorLockLogic.Event.NONE, logic.update(0), "dopo reset la prima lettura è riferimento");
        eq(DoorLockLogic.Event.LOCKED, logic.update(2), "blocco con valore 2");
        if (!DoorLockLogic.valid(0) || !DoorLockLogic.valid(4) || DoorLockLogic.valid(-1) || DoorLockLogic.valid(5))
            throw new AssertionError("validità valori");
        eq(Boolean.FALSE, DoorLockLogic.locked(0), "0 sbloccato");
        eq(Boolean.TRUE, DoorLockLogic.locked(2), "2 bloccato");
        eq(null, DoorLockLogic.locked(6), "6 sconosciuto");
        System.out.println("TUTTE OK");
    }
}
