package com.assetcare.passport;

import com.assetcare.common.Csv;
import com.assetcare.common.Pdf;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

final class PassportExport {
    private PassportExport() {}

    /** The timeline as a table. */
    static byte[] csv(Passport passport) {
        var out = new StringBuilder("occurred_at,type,summary,verification,source\r\n");
        for (var e : passport.timeline()) {
            out.append(String.join(",", Csv.cell(e.occurredAt().toString()), Csv.cell(e.type()), Csv.cell(e.summary()),
                    Csv.cell(e.verification()), Csv.cell(e.source()))).append("\r\n");
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    static byte[] pdf(Passport p) {
        var lines = new ArrayList<Pdf.Line>();
        var a = p.asset();
        heading(lines, "AssetCare passport", 18);
        line(lines, a.name());
        line(lines, "AssetCare ID: " + a.publicCode());
        line(lines, "Generated: " + date(p.generatedAt()));
        line(lines, "Entries are reported by owners unless marked otherwise. This report does not guarantee "
                + "the quality or authenticity of the asset.");

        heading(lines, "Asset", 13);
        field(lines, "Category", a.category());
        field(lines, "Brand", a.brand());
        field(lines, "Manufacturer", a.manufacturer());
        field(lines, "Model", a.model());
        field(lines, "Serial number", a.serialNumber());
        field(lines, "Condition (owner reported)", a.condition());
        field(lines, "Status", a.status());

        heading(lines, "Ownership", 13);
        p.ownership().forEach(o -> line(lines, date(o.from()) + " to " + (o.to() == null ? "now" : date(o.to()))
                + (o.yours() ? " (you)" : " (earlier owner)")));

        heading(lines, "Warranties", 13);
        if (p.warranties().isEmpty()) line(lines, "None recorded.");
        p.warranties().forEach(w -> line(lines, w.name() + " - " + w.type() + " - " + w.state()
                + (w.endsOn() == null ? "" : ", ends " + w.endsOn())
                + (w.fromPreviousOwner() ? " (from a previous owner)" : "")));

        heading(lines, "Purchases", 13);
        if (p.purchases().isEmpty()) line(lines, "None recorded.");
        p.purchases().forEach(x -> line(lines, String.join(" - ",
                x.purchasedOn() == null ? "Date not recorded" : x.purchasedOn().toString(),
                x.vendor() == null ? "Seller not recorded" : x.vendor(),
                x.price() == null ? "Price not recorded" : x.currency() + " " + x.price())
                + (x.fromPreviousOwner() ? " (from a previous owner)" : "")));

        heading(lines, "Maintenance", 13);
        if (p.maintenance().isEmpty()) line(lines, "None recorded.");
        p.maintenance().forEach(m -> line(lines, m.title() + " - " + m.status()
                + (m.completedAt() == null ? "" : " " + date(m.completedAt()))
                + (m.fromPreviousOwner() ? " (from a previous owner)" : "")));

        heading(lines, "Repairs", 13);
        if (p.repairs().isEmpty()) line(lines, "None recorded.");
        p.repairs().forEach(r -> line(lines, r.issue() + " - " + r.status() + " [" + r.verification() + "]"
                + (r.providerName() == null ? "" : ", " + r.providerName())
                + (r.completedOn() == null ? "" : ", " + r.completedOn())
                + (r.fromPreviousOwner() ? " (from a previous owner)" : "")));

        heading(lines, "Inspections", 13);
        if (p.inspections().isEmpty()) line(lines, "None recorded.");
        p.inspections().forEach(i -> line(lines, date(i.inspectedAt()) + " - condition " + i.condition()
                + (i.defects() == null ? "" : ", defects: " + i.defects())
                + (i.fromPreviousOwner() ? " (from a previous owner)" : "")));

        heading(lines, "Components fitted", 13);
        var fitted = p.components().stream().filter(c -> c.current()).toList();
        if (fitted.isEmpty()) line(lines, "None recorded.");
        fitted.forEach(c -> line(lines, c.name()
                + (c.serialNumber() == null ? "" : " - serial " + c.serialNumber())
                + (c.installedOn() == null ? "" : ", since " + c.installedOn())));

        heading(lines, "Documents on file", 13);
        if (p.documents().isEmpty()) line(lines, "None.");
        p.documents().forEach(d -> line(lines, d.title() + " (" + d.type() + ")"));

        heading(lines, "Timeline", 13);
        p.timeline().forEach(e -> line(lines, date(e.occurredAt()) + "  " + e.summary() + " [" + e.verification() + "]"));
        return Pdf.render(lines);
    }

    /** For a buyer: what is known about the state of the thing, and who says so. */
    static byte[] conditionReport(Passport p, List<byte[]> pictures) {
        var lines = new ArrayList<Pdf.Line>();
        var a = p.asset();
        heading(lines, "Condition report", 18);
        line(lines, a.name() + " - " + a.publicCode());
        line(lines, "Generated: " + date(p.generatedAt()));
        line(lines, "This is a record of what has been entered in AssetCare. It does not guarantee the quality or "
                + "authenticity of the item. Entries marked OWNER_REPORTED have not been independently checked.");
        field(lines, "Brand", a.brand());
        field(lines, "Model", a.model());
        field(lines, "Serial number", a.serialNumber());
        field(lines, "Current condition (owner reported)", a.condition());

        heading(lines, "Known defects", 13);
        var defects = p.inspections().stream().filter(i -> i.defects() != null).toList();
        if (defects.isEmpty()) line(lines, "None recorded. This does not mean there are none.");
        defects.forEach(i -> line(lines, date(i.inspectedAt()) + ": " + i.defects()));

        // Kept apart, so a buyer can tell what rests on the owner's word alone.
        var supported = p.repairs().stream().filter(r -> !"OWNER_REPORTED".equals(String.valueOf(r.verification()))
                && !"PROVIDER_SUBMITTED".equals(String.valueOf(r.verification()))).toList();
        heading(lines, "Approved or independently supported service history", 13);
        if (supported.isEmpty()) line(lines, "None recorded.");
        supported.forEach(r -> line(lines, r.issue() + " - " + r.status() + " [" + r.verification() + "]"
                + (r.providerName() == null ? "" : ", " + r.providerName())
                + (r.completedOn() == null ? "" : ", " + r.completedOn())));
        heading(lines, "Other repairs, not independently checked", 13);
        var others = p.repairs().stream().filter(r -> !supported.contains(r)).toList();
        if (others.isEmpty()) line(lines, "None recorded.");
        others.forEach(r -> line(lines, r.issue() + " - " + r.status() + " [" + r.verification() + "]"
                + (r.completedOn() == null ? "" : ", " + r.completedOn())));

        heading(lines, "Maintenance", 13);
        if (p.maintenance().isEmpty()) line(lines, "None recorded.");
        p.maintenance().forEach(m -> line(lines, m.title() + " - " + m.status()
                + (m.completedAt() == null ? "" : " " + date(m.completedAt()))));

        heading(lines, "Warranties", 13);
        var today = LocalDate.now(ZoneOffset.UTC);
        var live = p.warranties().stream().filter(w -> w.endsOn() == null || !w.endsOn().isBefore(today)).toList();
        if (live.isEmpty()) line(lines, "None current.");
        live.forEach(w -> line(lines, w.name() + (w.endsOn() == null ? "" : ", ends " + w.endsOn())));

        heading(lines, "Photographs on file", 13);
        var photos = p.documents().stream().filter(d -> "PHOTO".equals(String.valueOf(d.type()))).toList();
        if (photos.isEmpty()) line(lines, "None.");
        photos.forEach(d -> line(lines, d.title()));
        return Pdf.render(lines, pictures);
    }

    private static String date(java.time.Instant instant) {
        return LocalDate.ofInstant(instant, ZoneOffset.UTC).toString();
    }

    private static void heading(List<Pdf.Line> lines, String text, int size) {
        lines.add(new Pdf.Line("", false, 6));
        lines.add(new Pdf.Line(text, true, size));
    }

    private static void line(List<Pdf.Line> lines, String text) {
        lines.add(new Pdf.Line(text, false, 10));
    }

    private static void field(List<Pdf.Line> lines, String label, String value) {
        if (value != null) line(lines, label + ": " + value);
    }
}
