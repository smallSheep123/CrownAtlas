package cn.crownatlas.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import cn.crownatlas.service.ServiceConsent.Action;
import cn.crownatlas.service.ServiceConsent.Desk;
import cn.crownatlas.service.ServiceConsent.Form;
import cn.crownatlas.service.ServiceConsent.Posting;
import cn.crownatlas.service.ServiceConsent.Visit;

public final class ServiceConsentCheck {
    private static final UUID P = new UUID(1, 1);
    private static final UUID OTHER = new UUID(1, 2);
    private static final UUID FIRST = new UUID(2, 1);
    private static final UUID SECOND = new UUID(2, 2);
    private static final Desk NORTH = new Desk("camp/north", "guard", 3);
    private static final Desk SOUTH = new Desk("camp/south", "guard", 3);
    private static final Desk REVISED = new Desk("camp/north", "guard", 4);
    private static final Desk FOREIGN = new Desk("camp/north", "fleet", 3);
    private static final Posting SOLDIER = new Posting("guard", FIRST);
    private static final Optional<Action> JOIN = Optional.of(Action.ENLIST);
    private static final Optional<Action> LEAVE = Optional.of(Action.RETIRE);
    private static final Visit CIVIL = visit(NORTH, null, true, false);
    private static final Visit ACTIVE = visit(NORTH, SOLDIER, true, false);
    private static final Form APPLICATION = new Form(P, 1, NORTH, FIRST, Action.ENLIST);
    private static final Form RETIREMENT = new Form(P, 2, NORTH, FIRST, Action.RETIRE);

    private ServiceConsentCheck() {}

    private static Visit visit(Desk desk, Posting posting, boolean peace, boolean bound) {
        return new Visit(P, Optional.ofNullable(desk), Optional.ofNullable(posting), peace, bound);
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    private static void invalid(Runnable attempt) {
        try {
            attempt.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Accepted bad form");
    }

    public static void main(String[] args) {
        consent();
        recheck();
        termChanges();
        malformed();
        System.out.println("ServiceConsentCheck OK: disclosure, voluntary service, departure, terms, replay and reload");
    }

    private static void consent() {
        var blank = ServiceConsent.resume(P, 0);
        check(blank.answer(P, 1, JOIN, CIVIL).approved().isEmpty());
        var hidden = blank.present(APPLICATION, CIVIL, false);
        check(hidden.pending().isEmpty() && hidden.lastSession() == 1);
        check(hidden.present(APPLICATION, CIVIL, true) == hidden);
        check(hidden.answer(P, 1, JOIN, CIVIL).approved().isEmpty());
        var open = blank.present(APPLICATION, CIVIL, true);
        check(open.pending().orElseThrow().equals(APPLICATION));
        check(open.present(APPLICATION, CIVIL, true) == open);
        check(open.refresh(CIVIL) == open);
        var refused = open.answer(P, 1, Optional.empty(), CIVIL);
        check(refused.approved().isEmpty() && refused.after().pending().isEmpty());
        check(refused.after().answer(P, 1, JOIN, CIVIL).approved().isEmpty());
        var wrong = open.answer(P, 1, LEAVE, CIVIL);
        check(wrong.approved().isEmpty() && wrong.after().pending().isEmpty());
        var disconnected = ServiceConsent.resume(P, open.lastSession());
        check(disconnected.present(APPLICATION, CIVIL, true) == disconnected);
        check(disconnected.answer(P, 1, JOIN, CIVIL).approved().isEmpty());

        var stranger = new Visit(OTHER, CIVIL.desk(), Optional.empty(), true, false);
        check(open.answer(OTHER, 1, JOIN, CIVIL).after() == open);
        check(open.answer(P, 1, JOIN, stranger).after() == open);
        check(open.answer(P, 0, JOIN, CIVIL).after() == open);
        check(open.answer(P, 2, JOIN, CIVIL).after() == open);
        check(open.present(new Form(OTHER, 2, NORTH, FIRST, Action.ENLIST), stranger, true) == open);
        check(open.refresh(stranger) == open);

        var fresh = new Form(P, 2, NORTH, SECOND, Action.ENLIST);
        var denied = open.present(fresh, CIVIL, false);
        check(denied.lastSession() == 2 && denied.pending().isEmpty());
        check(denied.answer(P, 1, JOIN, CIVIL).approved().isEmpty());
        check(denied.answer(P, 2, JOIN, CIVIL).approved().isEmpty());
        var resumed = ServiceConsent.resume(P, denied.lastSession());
        check(resumed.present(fresh, CIVIL, true) == resumed);

        var wartime = visit(NORTH, null, false, false);
        var join = open.answer(P, 1, JOIN, wartime);
        check(join.approved().orElseThrow().equals(APPLICATION));
        check(join.after().answer(P, 1, JOIN, CIVIL).approved().isEmpty());
    }

    private static void recheck() {
        var blank = ServiceConsent.resume(P, 0);
        for (var current : List.of(visit(null, null, true, false), visit(SOUTH, null, true, false),
                visit(REVISED, null, true, false), visit(FOREIGN, null, true, false),
                visit(NORTH, null, true, true), ACTIVE)) {
            check(blank.present(APPLICATION, current, true).pending().isEmpty());
            var open = blank.present(APPLICATION, CIVIL, true);
            var closed = open.refresh(current);
            check(closed.pending().isEmpty());
            check(closed.answer(P, 1, JOIN, CIVIL).approved().isEmpty());
            var denied = open.answer(P, 1, JOIN, current);
            check(denied.after().pending().isEmpty() && denied.approved().isEmpty());
        }
        for (var current : List.of(visit(null, SOLDIER, true, false), visit(FOREIGN, SOLDIER, true, false),
                visit(NORTH, SOLDIER, false, false), visit(NORTH, SOLDIER, true, true),
                visit(NORTH, new Posting("fleet", FIRST), true, false),
                visit(NORTH, new Posting("guard", SECOND), true, false), CIVIL)) {
            check(blank.present(RETIREMENT, current, false).pending().isEmpty());
            var open = blank.present(RETIREMENT, ACTIVE, false);
            var closed = open.refresh(current);
            check(closed.answer(P, 2, LEAVE, ACTIVE).approved().isEmpty());
            var denied = open.answer(P, 2, LEAVE, current);
            check(denied.after().pending().isEmpty() && denied.approved().isEmpty());
            check(denied.after().answer(P, 2, LEAVE, ACTIVE).approved().isEmpty());
        }
    }

    private static void termChanges() {
        var first = ServiceConsent.resume(P, 0).present(APPLICATION, CIVIL, true).answer(P, 1, JOIN, CIVIL);
        check(first.approved().orElseThrow().term().equals(FIRST));
        // Free travel is not a retirement or a request to reopen an old conversation.
        var away = visit(null, SOLDIER, true, false);
        var after = first.after();
        for (int day = 0; day < 7; day++) check(after.refresh(away) == after);
        var retire = after.present(RETIREMENT, ACTIVE, false).answer(P, 2, LEAVE, ACTIVE);
        check(retire.approved().orElseThrow().equals(RETIREMENT));
        var next = new Form(P, 4, NORTH, SECOND, Action.ENLIST);
        var returning = ServiceConsent.resume(P, retire.after().lastSession()).present(next, CIVIL, true);
        check(returning.present(APPLICATION, CIVIL, true) == returning);
        check(returning.answer(P, 2, LEAVE, ACTIVE).after() == returning);
        var second = returning.answer(P, 4, JOIN, CIVIL);
        check(second.approved().orElseThrow().term().equals(SECOND));
        var oldTerm = new Form(P, 5, NORTH, FIRST, Action.RETIRE);
        var now = visit(NORTH, new Posting("guard", SECOND), true, false);
        check(second.after().present(oldTerm, now, false).pending().isEmpty());

        var change = new Form(P, 5, FOREIGN, SECOND, Action.ENLIST);
        var otherDesk = visit(FOREIGN, null, true, false);
        var replacement = returning.present(change, otherDesk, true);
        check(replacement.answer(P, 4, JOIN, CIVIL).after() == replacement);
        check(replacement.answer(P, 5, JOIN, otherDesk).approved().orElseThrow().equals(change));
        var end = new Form(P, Long.MAX_VALUE, NORTH, SECOND, Action.RETIRE);
        var finalVisit = second.after().present(end, now, false);
        var done = finalVisit.answer(P, Long.MAX_VALUE, LEAVE, now);
        check(done.approved().orElseThrow().equals(end));
        check(done.after().present(end, now, false) == done.after());
    }

    private static void malformed() {
        invalid(() -> new Desk(" ", "guard", 1));
        invalid(() -> new Desk("camp", "", 1));
        invalid(() -> new Desk("camp", "guard", 0));
        invalid(() -> new Posting("", FIRST));
        invalid(() -> new Form(P, 0, NORTH, FIRST, Action.ENLIST));
        invalid(() -> ServiceConsent.resume(P, -1));
        invalid(() -> new ServiceConsent(P, 2, Optional.of(APPLICATION)));
        invalid(() -> new ServiceConsent(OTHER, 1, Optional.of(APPLICATION)));
    }
}
