package com.kltyton.sortie.hangar;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Stock LV airframes use the pilot eye as their seat offset. The playable
 * passenger position is much lower. Route via a separate sill in vehicle space.
 * Longitudinal offsets follow the selected row, including rear passengers. */
record AccessCourse(Style style, double width, double aft, double rise, double foothold, double rail) {
    enum Style { WING, SKID, HULL, DOOR, OPEN, BIKE, GUN, BOAT }

    static AccessCourse find(String id) {
        return switch (id) {
            case "ywzj_vehicle:j10c" -> new AccessCourse(Style.WING, 1.91, .20, 2.98, .55, .24);
            case "ywzj_vehicle:j36" -> new AccessCourse(Style.WING, 2.48, .14, 3.81, .53, .36);
            case "ywzj_vehicle:rafale" -> new AccessCourse(Style.WING, 1.99, .25, 3.42, .56, .28);
            case "ywzj_vehicle:ah64d" -> new AccessCourse(Style.SKID, 1.72, .38, 1.78, .44, .42);
            case "ywzj_vehicle:ah_6" -> new AccessCourse(Style.SKID, 1.86, .12, 1.12, .39, .31);
            case "ywzj_vehicle:z10" -> new AccessCourse(Style.SKID, 1.65, .33, 1.49, .47, .36);
            case "ywzj_vehicle:ztl11" -> new AccessCourse(Style.HULL, 2.22, .47, 2.58, .49, .41);
            case "ywzj_vehicle:ztz99a" -> new AccessCourse(Style.HULL, 2.54, .85, 2.34, .52, .44);
            case "ywzj_vehicle:lav150" -> new AccessCourse(Style.HULL, 1.96, .55, 2.29, .42, .34);
            case "ywzj_vehicle:lav_ad" -> new AccessCourse(Style.HULL, 2.17, .41, 2.72, .55, .37);
            case "ywzj_vehicle:m1a2" -> new AccessCourse(Style.HULL, 2.62, .68, 2.53, .50, .48);
            case "ywzj_vehicle:dump_truck" -> new AccessCourse(Style.DOOR, 2.03, .31, 1.19, .54, .46);
            case "ywzj_vehicle:hiace" -> new AccessCourse(Style.DOOR, 1.58, .18, .46, .44, .33);
            case "ywzj_vehicle:htf5980" -> new AccessCourse(Style.DOOR, 2.48, .24, .81, .51, .39);
            case "ywzj_vehicle:cssa5" -> new AccessCourse(Style.DOOR, 1.89, .28, .57, .47, .38);
            case "ywzj_vehicle:atv_coyoto" -> new AccessCourse(Style.OPEN, 1.66, .11, .69, .41, .28);
            case "ywzj_vehicle:atv_mrzr4" -> new AccessCourse(Style.OPEN, 1.51, .16, .63, .46, .23);
            case "ywzj_vehicle:motorcycle" -> new AccessCourse(Style.BIKE, .87, .08, .19, .38, .21);
            case "ywzj_vehicle:bgm_71_tow" -> new AccessCourse(Style.GUN, 1.28, .19, .08, .48, .17);
            case "ywzj_vehicle:assault_boat" -> new AccessCourse(Style.BOAT, 1.68, .24, .72, .43, .30);
            default -> null;
        };
    }

    // LV subtracts a seated eye offset. A low cab (Hiace) can consequently report
    // feet below the pavement. Only the standing animation needs a walkable root.
    Vec3 seatAnchor(Vec3 origin, Vec3 seat) {
        return switch (style) {
            case DOOR, OPEN, BIKE -> new Vec3(seat.x, Math.max(seat.y, origin.y + .025), seat.z);
            default -> seat;
        };
    }

    Vec3 foot(Vec3 origin, Vec3 seat, Vec3 right, Vec3 forward, double approachSide) {
        Vec3 local = seat.subtract(origin);
        double x = local.dot(right);
        double side = Math.abs(x) > .26 ? Math.signum(x) : approachSide;
        return origin.add(right.scale(side * Math.max(width, Math.abs(x) + .62)))
                .add(forward.scale(local.dot(forward) - aft));
    }

    String clip() {
        return switch (style) {
            case WING -> "cockpit";
            case SKID -> "mi28_door";
            case HULL -> "t90_hatch";
            case GUN -> "step";
            case BOAT -> "deck";
            case OPEN, BIKE, DOOR -> "cab";
        };
    }

    double height(Vec3 origin, Vec3 entry) {
        return Math.max(.04, origin.y + rise - entry.y);
    }

    private static double ease(double x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static Vec3 through(double t, Vec3 a, Vec3 b, double tb, Vec3 c, double tc,
                                Vec3 d, double td, Vec3 e, double te) {
        if (t < tb) return a.lerp(b, ease(t / tb));
        if (t < tc) return b.lerp(c, ease((t - tb) / (tc - tb)));
        if (t < td) return c.lerp(d, ease((t - tc) / (td - tc)));
        return d.lerp(e, ease((t - td) / (te - td)));
    }

    Vec3 point(Vec3 origin, Vec3 seat, Vec3 entry, Vec3 right, boolean exit, double time) {
        // Disengage before lifting the pilot. On exit look down and find
        // the ladder while still supporting the body on the open cockpit.
        boolean high = style == Style.WING || style == Style.HULL || style == Style.SKID;
        double release = high ? .16 : style == Style.BOAT || style == Style.GUN ? .10 : .16;
        double end = high ? .88 : .81;
        double t = exit ? end * (1 - Mth.clamp((time - release) / (.925 - release), 0, 1)) : time;
        double h = height(origin, entry);
        Vec3 inward = right.scale(entry.subtract(origin).dot(right) > 0 ? -1 : 1);
        Vec3 sill = new Vec3(seat.x, entry.y + h + .08, seat.z);
        Vec3 top = entry.add(0, h, 0);
        if (style == Style.WING) {
            double climb = Mth.clamp((t - .04) / (foothold - .04), 0, 1);
            // The boot is about .19 m ahead of the hips on each rung.
            // Keep the body clear of the chine until the final hand transfer.
            double rate = .65 * climb + .35 * ease(climb);
            if (t <= foothold) return entry.add(inward.scale(.16 * ease(climb * 6) + .41 * rate)).add(0, h * rate, 0);
            Vec3 brace = top.add(inward.scale(.57));
            Vec3 shoulder = sill.subtract(inward.scale(.52 + rail));
            return through(t - foothold, brace, shoulder, .65 - foothold, sill.add(0,.08,0), .746 - foothold,
                    sill, .766 - foothold, seat, end - foothold);
        }
        return switch (style) {
            case HULL -> through(t, entry, entry.add(inward.scale(rail)).add(0, h * .55, 0), .27,
                    top.add(inward.scale(.7)), foothold, sill, .743, seat, end);
            case SKID -> through(t, entry, entry.add(inward.scale(rail)).add(0, h * .37, 0), .25,
                    top.add(inward.scale(.53)), foothold, sill, .715, seat, end);
            case DOOR -> through(t, entry, entry.subtract(inward.scale(.075)), .24,
                    entry.add(inward.scale(rail)).add(0, h * .7, 0), foothold,
                    top.lerp(sill, .68), .652, seat, end);
            case BOAT, OPEN -> through(t, entry, entry.add(inward.scale(.13)), .16,
                    top.add(inward.scale(rail)), foothold, sill, .615, seat, end);
            case BIKE -> through(t, entry, entry.add(inward.scale(rail)), .23, top.add(inward.scale(.35)),
                    foothold, sill, .61, seat, end);
            case GUN -> through(t, entry, entry.lerp(seat,.16), .24, entry.lerp(seat,.52), foothold,
                    entry.lerp(seat,.83), .64, seat, end);
            default -> throw new IllegalStateException(style.name());
        };
    }
}
