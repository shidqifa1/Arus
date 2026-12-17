import id.arus.personal.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.io.*;
import java.util.zip.*;

public class FunctionalSmoke {
    static int passed = 0;
    static void check(boolean ok, String name) { if (!ok) throw new AssertionError(name); passed++; }
    static Entry entry(String account, long cents, String direction, String description, long time, boolean review) {
        return new Entry(0, account, cents, direction, description, "Lainnya", time, "Test", UUID.randomUUID().toString(), review, null);
    }
    static byte[] xlsx() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("xl/sharedStrings.xml"));
            zip.write(("<sst><si><t>Tanggal</t></si><si><t>Debit</t></si><si><t>Kredit</t></si><si><t>Keterangan</t></si><si><t>Beli kopi</t></si></sst>").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            zip.write(("<worksheet><sheetData>" +
                "<row r='1'><c r='A1' t='s'><v>0</v></c><c r='B1' t='s'><v>1</v></c><c r='C1' t='s'><v>2</v></c><c r='D1' t='s'><v>3</v></c></row>" +
                "<row r='2'><c r='A2'><v>46372</v></c><c r='B2'><v>25000</v></c><c r='D2' t='s'><v>4</v></c></row>" +
                "</sheetData></worksheet>").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }
    public static void main(String[] args) throws Exception {
        check(NoticeParser.INSTANCE.accountForPackage("com.bcadigital.blu").equals("blu"), "blu package");
        check(NoticeParser.INSTANCE.accountForPackage("id.bni.wondr").equals("wondr"), "wondr package");
        check(NoticeParser.INSTANCE.accountForPackage("com.gojek.gopay").equals("gopay"), "consumer gopay package");
        check(NoticeParser.INSTANCE.accountForPackage("id.dana").equals("dana"), "dana package");
        check(NoticeParser.INSTANCE.accountForPackage("id.bni.wfb") == null, "wondr merchant excluded");
        check(NoticeParser.INSTANCE.accountForPackage("com.gojek.gopay.merchant") == null, "gopay merchant excluded");
        check(NoticeParser.INSTANCE.accountForPackage("Shopping app") == null, "other app ignored");
        ParsedNotice out = NoticeParser.INSTANCE.parse("Pembayaran berhasil Rp25.000 di Warung");
        check(out != null && out.getAmountCents() == 2500000 && out.getDirection().equals("out") && !out.getReview(), "outgoing notice");
        ParsedNotice in = NoticeParser.INSTANCE.parse("Transfer masuk Rp1.250.000 dari teman");
        check(in != null && in.getAmountCents() == 125000000 && in.getDirection().equals("in"), "incoming notice");
        ParsedNotice ambiguous = NoticeParser.INSTANCE.parse("Pembayaran berhasil Rp25.000. Saldo Rp75.000");
        check(ambiguous != null && ambiguous.getReview(), "multiple amounts require review");
        check(NoticeParser.INSTANCE.parse("Kode OTP 123456 untuk transfer Rp25.000") == null, "otp ignored");
        ParsedNotice bluIn = NoticeParser.INSTANCE.parse("Dana sebesar Rp. 125.000 telah masuk ke bluAccount kamu");
        check(bluIn != null && bluIn.getDirection().equals("in") && bluIn.getAmountCents() == 12500000 && !bluIn.getReview(), "blu incoming sample");
        ParsedNotice bluOut = NoticeParser.INSTANCE.parse("Transaksi di Merchant Rp. 25.000 berhasil");
        check(bluOut != null && bluOut.getDirection().equals("out") && bluOut.getAmountCents() == 2500000 && !bluOut.getReview(), "blu qris sample");
        ParsedNotice genericOut = NoticeParser.INSTANCE.parse("Transaksi berhasil Rp75.000", "wondr");
        check(genericOut != null && genericOut.getDirection().equals("out") && !genericOut.getReview(), "generic successful transaction exits");
        ParsedNotice received = NoticeParser.INSTANCE.parse("Diterima dari teman dengan Rp. 80.000", "dana");
        check(received != null && received.getDirection().equals("in") && !received.getReview(), "received from enters");
        ParsedNotice danaMasuk = NoticeParser.INSTANCE.parse("Dana masuk dari teman sejumlah Rp. 90.000", "blu");
        check(danaMasuk != null && danaMasuk.getDirection().equals("in") && !danaMasuk.getReview(), "dana masuk enters");
        ParsedNotice receivedAfter = NoticeParser.INSTANCE.parse("Dana sebanyak Rp. 40.000 diterima dari teman", "gopay");
        check(receivedAfter != null && receivedAfter.getDirection().equals("in") && !receivedAfter.getReview(), "received after amount enters");
        ParsedNotice walletTopup = NoticeParser.INSTANCE.parse("Top up berhasil Rp. 100.000", "gopay");
        check(walletTopup != null && walletTopup.getDirection().equals("in") && !walletTopup.getReview(), "gopay topup enters");
        ParsedNotice walletIsiUlang = NoticeParser.INSTANCE.parse("Isi ulang berhasil Rp. 35.000", "dana");
        check(walletIsiUlang != null && walletIsiUlang.getDirection().equals("in") && !walletIsiUlang.getReview(), "dana isi ulang enters");
        ParsedNotice bankTopup = NoticeParser.INSTANCE.parse("Berhasil top up ke GoPay sebesar Rp. 100.000", "blu");
        check(bankTopup != null && bankTopup.getDirection().equals("out") && !bankTopup.getReview(), "blu topup exits");
        ParsedNotice bankIsiUlang = NoticeParser.INSTANCE.parse("Isi ulang DANA Rp. 35.000 berhasil", "wondr");
        check(bankIsiUlang != null && bankIsiUlang.getDirection().equals("out") && !bankIsiUlang.getReview(), "wondr isi ulang exits");
        ParsedNotice bankDeposit = NoticeParser.INSTANCE.parse("Setor tunai Rp. 250.000 berhasil", "wondr");
        check(bankDeposit != null && bankDeposit.getDirection().equals("in") && !bankDeposit.getReview(), "bank cash deposit enters");
        ParsedNotice walletSuccessTopup = NoticeParser.INSTANCE.parse("Transaksi berhasil top up Rp. 60.000", "gopay");
        check(walletSuccessTopup != null && walletSuccessTopup.getDirection().equals("in") && !walletSuccessTopup.getReview(), "wallet topup overrides generic success");
        ParsedNotice contradictory = NoticeParser.INSTANCE.parse("Dana masuk, transfer berhasil Rp. 50.000", "blu");
        check(contradictory != null && contradictory.getReview(), "contradictory direction needs review");
        ParsedNotice unknownTopup = NoticeParser.INSTANCE.parse("Top up berhasil Rp. 100.000");
        check(unknownTopup != null && unknownTopup.getReview(), "topup without source needs review");
        ParsedNotice unfamiliar = NoticeParser.INSTANCE.parse("Transaksi Rp25.000 di merchant baru");
        check(unfamiliar != null && unfamiliar.getReview(), "unknown transaction format requires review");
        check(NoticeParser.INSTANCE.parse("Transfer berhasil Rp50.000 dan uang masuk Rp50.000") != null && NoticeParser.INSTANCE.parse("Transfer berhasil Rp50.000 dan uang masuk Rp50.000").getReview(), "conflicting direction review");
        check(IngestKt.parseRupiahNumber("1.234,56") == 123456L, "decimal rupiah");
        check(IngestKt.parseRupiahNumber("1.000.000") == 100000000L, "million rupiah");
        check(IngestKt.parseDate("17/12/2026 10:30") != null, "slash date");
        check(IngestKt.parseDate("46372") != null, "excel serial date");
        long date = IngestKt.parseDate("17/12/2026 10:30");
        String csv = "Tanggal;Debit;Kredit;Keterangan\n17/12/2026 10:30;25.000;;\"Beli kopi, pagi\"\n17/12/2026 11:00;;100.000;Transfer masuk\n";
        ImportPreview preview = StatementImporter.INSTANCE.previewBytes("mutasi.csv", csv.getBytes(StandardCharsets.UTF_8), "blu", Collections.emptyList());
        check(preview.getError() == null && preview.getCandidates().size() == 2, "csv rows");
        check(preview.getCandidates().get(0).getEntry().getDirection().equals("out") && preview.getCandidates().get(0).getEntry().getAmountCents() == 2500000, "csv debit");
        check(preview.getCandidates().get(1).getEntry().getDirection().equals("in"), "csv credit");
        ImportPreview dup = StatementImporter.INSTANCE.previewBytes("mutasi.csv", csv.getBytes(StandardCharsets.UTF_8), "blu", Collections.singletonList(entry("blu", 2500000, "out", "Pembayaran berhasil", date, false)));
        check(dup.getCandidates().get(0).getDuplicate(), "notice and statement duplicate");
        ImportPreview repeat = StatementImporter.INSTANCE.previewBytes("mutasi.csv", csv.getBytes(StandardCharsets.UTF_8), "blu", Arrays.asList(preview.getCandidates().get(0).getEntry(), preview.getCandidates().get(1).getEntry()));
        check(repeat.getCandidates().stream().allMatch(ImportCandidate::getDuplicate), "repeat import duplicate");
        String repeatedRows = "Tanggal,Debit,Kredit,Keterangan\n17/12/2026 10:30,25000,,Kopi\n17/12/2026 10:30,25000,,Kopi\n";
        ImportPreview repeated = StatementImporter.INSTANCE.previewBytes("repeat.csv", repeatedRows.getBytes(StandardCharsets.UTF_8), "blu", Collections.emptyList());
        check(repeated.getCandidates().size() == 2 && repeated.getCandidates().get(1).getDuplicate(), "duplicate within one file");
        String unknownDirection = "Tanggal,Nominal,Jenis,Keterangan\n17/12/2026,25000,Pembelian,Kopi\n";
        ImportPreview unknown = StatementImporter.INSTANCE.previewBytes("unknown.csv", unknownDirection.getBytes(StandardCharsets.UTF_8), "blu", Collections.emptyList());
        check(unknown.getCandidates().isEmpty() && unknown.getSkipped() == 1, "unknown direction skipped safely");
        ImportPreview sheet = StatementImporter.INSTANCE.previewBytes("mutasi.xlsx", xlsx(), "blu", Collections.emptyList());
        check(sheet.getError() == null && sheet.getCandidates().size() == 1 && sheet.getCandidates().get(0).getEntry().getAmountCents() == 2500000, "xlsx row");
        long baseline = IngestKt.parseDate("17/12/2026 09:00");
        Account account = new Account("blu", "blu", 0, 10000000, baseline);
        long result = LedgerKt.balance(account, Arrays.asList(entry("blu", 2500000, "out", "Beli kopi", date, false), entry("blu", 99900, "in", "Perlu cek", date, true), entry("gopay", 1000000, "in", "Other account", date, false)));
        check(result == 7500000, "balance ignores review and other account");
        check(TrainingCapture.INSTANCE.shouldCapture("Transaksi di Alfamart Rp. 25.000 berhasil"), "training captures money notification");
        check(!TrainingCapture.INSTANCE.shouldCapture("Kode OTP untuk transfer Rp. 25.000"), "training skips security notification");
        check(TrainingCapture.INSTANCE.shouldCapture("Promo diskon hari ini"), "training keeps non-monetary source notice for diagnosis");
        check(!TrainingCapture.INSTANCE.shouldCapture(""), "training skips empty notice");
        for (String row : java.nio.file.Files.readAllLines(java.nio.file.Path.of("checks/notice-fixtures.tsv"))) {
            if (row.isBlank() || row.startsWith("#")) continue;
            String[] fields = row.split("\t", 4);
            check(fields.length == 4, "fixture has four columns");
            ParsedNotice notice = NoticeParser.INSTANCE.parse(fields[3], fields[0]);
            check(notice != null && notice.getDirection().equals(fields[1]) && notice.getReview() == Boolean.parseBoolean(fields[2]) && notice.getAmountCents() == 2500000L, "fixture: " + fields[3]);
        }
        String masked = TrainingCapture.INSTANCE.sanitize("Transaksi di Alfamart Rp. 25.000 berhasil. Diterima dari Budi dengan Rp. 5.000. Email budi@example.com akun 1234567890 https://example.com/detail");
        check(!masked.contains("Alfamart") && !masked.contains("Budi") && !masked.contains("25.000") && !masked.contains("1234567890") && !masked.contains("example.com"), "training masks private fields");
        check(masked.contains("Rp. **.***"), "training preserves amount pattern");
        TrainingSample sample = new TrainingSample(1, "blu", System.currentTimeMillis(), masked, "Tercatat keluar");
        String report = TrainingCapture.INSTANCE.report(Collections.singletonList(sample));
        check(report.contains("blu by BCA Digital") && report.contains("Tercatat keluar") && !report.contains("Alfamart"), "training report uses masked content");
        System.out.println("PASS " + passed + " functional checks");
    }
}
