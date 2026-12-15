package com.example.tuttiabordo.data.source;

import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.CrowdingLevel;
import com.example.tuttiabordo.model.CrowdingReport;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.ServiceAlert;
import com.example.tuttiabordo.model.ServiceDays;
import com.example.tuttiabordo.util.PolylineDecoder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Factory del dataset controllato delle linee universitarie UNISA (Salerno, Baronissi, Valle
 * dell'Irno, Agro Nocerino), usato sia in modalità offline ({@link LocalTransitRepository}) sia
 * come fallback istantaneo prima del bootstrap remoto ({@link com.example.tuttiabordo.data.remote.RemoteTransitRepository}).
 * I nomi delle linee (11, 17, 23, 83) e le coordinate delle 15 fermate rispecchiano la rete
 * universitaria reale verso i campus di Fisciano e Baronissi; i tracciati di ciascuna direzione
 * sono memorizzati in formato <em>Google Encoded Polyline</em> a partire dalla rete stradale
 * reale (OSRM/OpenStreetMap, tolleranza 5 m), garantendo aderenza stradale anche offline.
 */
public final class UnisaDatasetFactory {

    /** Prefisso degli identificativi dei dati precaricati (non persistiti come input utente). */
    static final String SEED_PREFIX = "seed-";

    // --- Fermate UNISA -----------------------------------------------------------------------
    private static final BusStop SA_CONCORDIA = stop("SA_CONC", "Salerno - P.zza della Concordia", 40.6738, 14.7705);
    private static final BusStop SA_STAZIONE = stop("SA_FS", "Salerno - Stazione FS", 40.6757, 14.7726);
    private static final BusStop SA_TORRIONE = stop("SA_TORR", "Salerno - Torrione", 40.6693, 14.7853);
    private static final BusStop SA_FRATTE = stop("SA_FRAT", "Salerno - Fratte", 40.6968, 14.7706);
    private static final BusStop COPERCHIA = stop("PEL_COP", "Pellezzano - Coperchia", 40.7148, 14.7719);
    private static final BusStop BARONISSI_FS = stop("BAR_FS", "Baronissi - Stazione", 40.7437, 14.7667);
    private static final BusStop BARONISSI_CENTRO = stop("BAR_CEN", "Baronissi - P.zza della Repubblica", 40.7466, 14.7706);
    private static final BusStop CAMPUS_BARONISSI = stop("UNISA_BAR", "Campus UNISA Baronissi (Medicina)", 40.7509, 14.7752);
    private static final BusStop LANCUSI = stop("FIS_LAN", "Fisciano - Lancusi", 40.7623, 14.7818);
    private static final BusStop CAMPUS_FISCIANO = stop("UNISA_FIS", "Campus UNISA Fisciano - Terminal Bus", 40.7731, 14.7893);
    private static final BusStop NOCERA_INF = stop("NOC_INF", "Nocera Inferiore - Stazione FS", 40.7447, 14.6413);
    private static final BusStop NOCERA_SUP = stop("NOC_SUP", "Nocera Superiore - Centro", 40.7421, 14.6729);
    private static final BusStop ROCCAPIEMONTE = stop("ROC_FS", "Roccapiemonte - Stazione", 40.7612, 14.6927);
    private static final BusStop CASTEL_SAN_GIORGIO = stop("CSG_CEN", "Castel San Giorgio - Centro", 40.7811, 14.6991);
    private static final BusStop MERCATO_SAN_SEVERINO = stop("MSS_FS", "Mercato S. Severino - Stazione", 40.7862, 14.7558);

    // --- Tracciati stradali reali (OSRM/OSM, encoded polyline, tolleranza 5 m) ---------------
    private static final String POLY_11A =
            "ebgwFszcyATs@Ei@qCqAw@y@[m@DWo@w@a@h@?Pj@z@~A`A}CpOoF}BuSwYv@uBAY{CS_Df@a@SOs@sA_@gJmFYJy@vBi@DMf@cD?kDc@yGwBiAHsEjBgBPsDEw@SwBgByCS_@pEoG_A{DxBcAdDc@b@mFNuB_@}ICHVtAb@hBlB}@Tb@nARhDkBzKjB{KSiDc@oA|@UiBmBuAc@IWwA@sFhBuFbFgDbBg@e@G}BWo@oAq@{FnCa@?eCcBaDi@{FeCkAnAcAPcCWeDb@u@b@c@xAoClBkAlEJdCiB|BgByB}DaA{CaBaCoBoAKmAh@o@pARhDWhDwCvFi@hBgAjGu@|AgDz@wBgCaF}Ba@sAgEa@iDdAq@`A]~CoGdIKd@j@nAETeBs@Ic@n@oCbAyAbAy@?U_FpCsCtEMb@Bn@|CtBRj@AlB[|@e@XkALy@W_ATyGbEGYvBaB?Y}@n@wCXwAl@mBc@_CmBg@KiFzCoAWcBgBoBcAaAGmFrAu@~A}ARkAsA}Bu@wAf@{DFGiCa@wAcGuAmBoB{B_@[F_Bc@}@kCuG{CcBoDAYo@EeMqI{BcA_Ds@oCgCLkIiCTmEOoD_AoEuCWgD@kN_@qCUBSl@iAd@}@K[|@eDdCqC`BuA^?|@kASiJQyCa@gi@wM_C[_CDs@a@Qq@]_@Am@j@eKk@{NLyBrBsCxGp@`D]e@sLLiAs@ByEsAa@iBd@sCfAwLvBmQ`ByG}CaB_B_B]}CcCW{@mAk@SgGhA_@n@Kt@XfCG\\y@`@eE`Fq@XNjA[fDa@?WYE_Ds@wBsInF_@t@W~BcAbAYkAaPjK]oAJG";
    private static final String POLY_11R =
            "yozwFipgyAKF\\nA`PkKpDzLtHgIpAgLdAUnCuDr@O\\kA^MzFBvEc@`Aw@n@D~A~A|C`BaBxGwBlQgAvLe@rC`@hBrFtAp@vNaD\\yGq@sBrCMxBj@zNk@|IAbCJTr@XN|@~Ai@rBBjk@jNxC`@hJPjAR?}@tA_@fJeG?_@S?CZPF~CcATPLrAMzRrFlDnD~@lFLxI}@ZbHo@tFnFxBtLbIfArBZ~AzB^tCtAh@d@j@vB~Ab@ZGzB^lBnBbGtA`@vAFhCzDGvAg@|Bt@jArA|ASt@_BlFsA`AFnBbAbBfBnAVZE`EqCZCvCxBlBb@nB|@?qB~BS|@o@?XwB`BFXxGcE~@Ux@VjAMd@YZ}@@mBSk@}CuBCo@Lc@rCuE~EqC?TcAx@cAxAo@nCHb@dBr@DUk@oAJe@nGeI\\_Dp@aAhDeAfE`@`@rA`F|BvBfCfD{@t@}AfAkGh@iBvCwFViDSiDn@qAlAi@nAJ`CnBzC`B|D`AfBxBhB}BKeCjAmEnCmBb@yAt@c@dDc@bCVbAQjAoAzFdC`Dh@dCbB`@?zFoCnAp@Vn@F|Bf@d@fDcBtFcFrFiBvAAHVtAb@hBlB}@Tb@nARhDkBzKjB{KSiDc@oA|@UiBmBuAc@IW|IBtB^lFOb@c@bAeDbE}BdEn@jQ`EfGNjB|CbEhBxAbDdAhAvIxHdMtMfd@|M~EiT~AoDtBqGEi@qCqAq@q@a@u@DWg@u@i@f@j@lA~A`Am@pCfD`BZeA";
    private static final String POLY_17A =
            "yefwFyvfyAaGjNaB`KoBU_Al@eG~\\QjBk@dBkBhKaC|DSBm@eAg@l@l@hA~A`A}CpOoF}BmSkYGKv@uBAY{CS_Df@a@SOs@sA_@gJmFYJy@vBi@DMf@cD?kDc@yGwBiAHsEjBgBPsDEw@SwBgByCS_@pEoG_A{DxBcAdDc@b@mFNuB_@}ICHVtAb@hBlB}@Tb@nARhDkBzKjB{KSiDc@oA|@UiBmBuAc@IW|IBtB^lFOb@c@bAeDbE}BvBVfKbCH}@s@O\\}CjBnAdEF~BYjEiBaAuFYUyFDkEr@{CPgBIeJwEmCcJyAoCoEwGy@mBi@}DVaAd@Qz@f@TpBYtB}ApCgDlEqD`D}BtAqDbAm[hBeGAqDaAqMaGsCa@iE@sOhEc_@pD{OnB}Bt@sLfGwD`Aii@fBuIYeJ_CaIqEcEwD_S}UwGeGoE_DwGcDuEaBmMcCmvAqPuD]kIOaJh@qJhBkl@vT_DQuCyA{@oAM_B|@mG^iAh@St@ZjA|C~NuJ]oAJG";
    private static final String POLY_17R =
            "yozwFipgyAKF\\nA`PkKpDzLtHgIpAgL`AQrCyDj@MVvAWrKJjDlAnHZp@p@`@v@AhD_BrI?xDZlvArPvMfC`HjChKlGtGfGvUrXlEjD|HvDrGvApCRpOO|^qAzDaAlPeIxOkBz\\}CnDq@|G}BpCk@jE@lC^nM|FpDbAzCHl[qAzGwA`CuAjIaH|@Qr@DxBxAfBtCnAbGt@tL`A~AbADxBeBnB]zIb@rD}@lEYl@Rt@~DsEjB_EN_CKkCsByCS_@pEoG_A{DxBcAdDc@b@mFNuB_@}ICHVtAb@hBlB}@Tb@nARhDkBzKjB{KSiDc@oA|@UiBmBuAc@IW|IBtB^lFOb@c@jAkDrDsB|@BzUhFdBCjDV`BxCbEhBxAbDdAhAvIxHdMtMfd@|M~EiT~AoDtBqGEi@qCqAq@q@a@u@DWg@u@k@j@l@hA~A`Am@pCfD`BbC_IxDiPnEsWnRyd@aEuDS`@";
    private static final String POLY_23A =
            "owtwFaccyAVwAq@m@iDaB_Ds@oCgCLkIiCTmEOoD_AoEuCWgD@kN_@qCUBSl@iAd@}@K[|@eDdCqC`BuA^?|@kASiJQyCa@gi@wM_C[_CDs@a@Qq@]_@Am@j@eKk@{NLyBrBsCxGp@`D]e@sLLiAs@ByEsAa@iBd@sCfAwLvBmQ`ByG}CaB_B_B]}CcCW{@mAk@SgGhA_@n@Kt@XfCG\\y@`@eE`Fq@XNjA[fDa@?WYE_Ds@wBsInF_@t@W~BcAbAYkAaPjK]oAJG";
    private static final String POLY_23R =
            "yozwFipgyAKF\\nA`PkKpDzLtHgIpAgLdAUnCuDr@O\\kA^MzFBvEc@`Aw@n@D~A~A|C`BaBxGwBlQgAvLe@rC`@hBrFtAp@vNaD\\yGq@sBrCMxBj@zNk@|IBtCx@\\R`AzAm@rBBjk@jNxC`@hJPjAR?}@tA_@fJeG?_@S?CZPF~CcATPLrAMzRrFlDnD~@lFLxI}@ZbHo@tF`EzA~AjAWvA";
    private static final String POLY_83A =
            "k}twFksjxA_DGg@{@lCcV@wAiA}CFsAj@qBb@}@v@s@vHmEdB{BhHNZiHbAqv@`@yNA_Lj@oTj@kIrAyIk@Wz@qCeK_AwEcA_FCMoA_B_FAy@OQyAr@aEt@}MdFy@mGwBwHuByNiEcRgFsHiCiIZiQeImC_BaBwLwHoFmEqOeK}FsEEr@}AhE|JvDv@iDqIkGEr@yDtLsEgCsNeGqLgHkDQkCq@yAJoDnBqF`A_LzCkBRqHu@}F{CG_JScAs@yAw@s@aD_AeDoBRgLwKu@@tGVd@l@LEn@vCn@e@bCnFvBf@Qp@J`B{@{EeCbAog@KgDHy@UkAa@cIZwo@ViIb@_@fBI`Bs@x@i@ZmAIcYUsBwAeFR}Et@mHRaIsBcMMyCLqIO{BgDsLaAyAc@uAsAwAw@{BGo@L_Ai@{@q@kEuDoQ~AeIF{ETaC~@wCfC_Ei@aJgAkIDaC_@MsAeFiCkHsFeJ}BmFmDjEDNm@r@}@xBsAdBo@vDCrA^}EfBsCB`Qh@dA~BRrBoBm@_B@_@~IuHaD{E_DcHgDsDkAmClDgBl@gJXiBhEqH`@SxBKNQ^wC\\QvFWhAb@ZUOiCp@yKBsQ~@gV?aB_AyHDqCbB_K|GoFzA_Cr@sB\\wCz@iOnBoMp@aAh@HhB|E~NuJ]oAJG";
    private static final String POLY_83R =
            "yozwFipgyAKF\\nA_OtJyB{GSBw@pBoBnM{@hO]vCs@rB{A~B}GnFuAlHQhC@jDZbDAlA`@vAA|A}@hSCrQq@xKa@|As@\\wFV]P_@vCOPyBJa@RiEpHYhBm@fJ}DrB{@bBvC\\fDrDmDjEDNm@r@}@xBsAdBc@fBObD^}EfBsCB`QXx@d@TnNp@lDxIxDa@x@|GCtDe@jCcCtGU`CGzE_BdIxDvQf@lDRvDlAdCl@fChAd@`AxAfDrLNzBMbILfDrBbMS`I}AfQJRh@Jt@hCTrBHbY[lAy@h@aBr@wBP]v@IjC_@tt@x@pRo@fZwKu@@tGVd@l@LEn@vCn@e@bCnFvBjApFB~E~IfA|FzCpHt@bCYfKuCpFaAnDoBxAKjCp@jDPxOdJ~IlDhAaFrLnFzE~Av@iD|LlInFlEvLvH~A`BbMdEjEzClFdCxBMrDqC|EBfASxDoDxLoAh@Fb@`@MhMa@dACdFy@hIBfEh@hDBnEQr@XV\\s@fBIn@i@pBe@eCp]nAHrA_BIjFrCZ\\|AWrFuBIgE_AOtHjNi@`B\\sAxIk@jIk@nT@~Ka@xNcApv@o@dKc@fMFZnBpCvCfDdAvBh@fCPpE]lTS^a@Je\\eAS[hBmGm@_@}AE";

    private UnisaDatasetFactory() {
    }

    /** @return le linee di andata verso i Campus e le rispettive linee di ritorno su strade reali */
    public static List<BusLine> createLines() {
        List<BusLine> all = new ArrayList<>(8);
        addPair(all, line11(), POLY_11R);
        addPair(all, line17(), POLY_17R);
        addPair(all, line23(), POLY_23R);
        addPair(all, line83(), POLY_83R);
        return all;
    }

    private static void addPair(List<BusLine> target, BusLine outbound, String returnEncodedPolyline) {
        target.add(outbound);
        target.add(reversed(outbound, PolylineDecoder.decode(returnEncodedPolyline)));
    }

    /** @return le corse programmate con validità per giorno della settimana */
    public static List<ScheduledTrip> createTrips() {
        List<ScheduledTrip> trips = new ArrayList<>();
        // Linea 11 (collegamento ordinario via SS88: corse base giornaliere + rinforzi Lun-Sab)
        addTrips(trips, "11A", "06:45", "18:45", 60, ServiceDays.DAILY);
        addTrips(trips, "11A", "07:15", "18:15", 60, ServiceDays.WEEKDAYS_AND_SATURDAY);
        addTrips(trips, "11R", "07:30", "19:30", 60, ServiceDays.DAILY);
        addTrips(trips, "11R", "08:00", "20:00", 60, ServiceDays.WEEKDAYS_AND_SATURDAY);

        // Linea 17 (diretta universitaria: rinforzi feriali mattutini + corse Lun-Sab)
        addTrips(trips, "17A", "07:00", "12:00", 40, ServiceDays.WEEKDAYS_AND_SATURDAY);
        addTrips(trips, "17A", "07:20", "11:20", 40, ServiceDays.WEEKDAYS);
        addTrips(trips, "17A", "13:00", "18:00", 60, ServiceDays.WEEKDAYS_AND_SATURDAY);
        addTrips(trips, "17R", "11:00", "15:00", 40, ServiceDays.WEEKDAYS_AND_SATURDAY);
        addTrips(trips, "17R", "11:20", "14:40", 40, ServiceDays.WEEKDAYS);
        addTrips(trips, "17R", "16:00", "20:00", 30, ServiceDays.WEEKDAYS_AND_SATURDAY);

        // Linea 23 (navetta Valle dell'Irno Baronissi-Fisciano)
        addTrips(trips, "23A", "07:15", "19:15", 45, ServiceDays.WEEKDAYS_AND_SATURDAY);
        addTrips(trips, "23R", "08:00", "20:00", 45, ServiceDays.WEEKDAYS_AND_SATURDAY);

        // Linea 83 (Agro Nocerino-Sarnese -> Fisciano)
        addTrips(trips, "83A", "06:40", "17:40", 60, ServiceDays.WEEKDAYS_AND_SATURDAY);
        addTrips(trips, "83A", "07:10", "08:10", 30, ServiceDays.WEEKDAYS);
        addTrips(trips, "83R", "12:30", "20:30", 60, ServiceDays.WEEKDAYS_AND_SATURDAY);
        return trips;
    }

    /**
     * Storico iniziale di affollamento: mattina affollata verso i Campus, pomeriggio affollato
     * al rientro, così le differenze tra fasce orarie sono subito visibili.
     */
    public static List<CrowdingReport> createSeedReports() {
        return Arrays.asList(
                report("17A", "07:40", CrowdingLevel.HIGH),
                report("17A", "08:00", CrowdingLevel.HIGH),
                report("17A", "08:20", CrowdingLevel.HIGH),
                report("17A", "08:40", CrowdingLevel.MEDIUM),
                report("17A", "14:00", CrowdingLevel.LOW),
                report("17A", "15:00", CrowdingLevel.LOW),
                report("11A", "07:45", CrowdingLevel.HIGH),
                report("11A", "08:15", CrowdingLevel.MEDIUM),
                report("11A", "12:15", CrowdingLevel.LOW),
                report("11A", "15:45", CrowdingLevel.LOW),
                report("23A", "08:00", CrowdingLevel.MEDIUM),
                report("23A", "08:45", CrowdingLevel.MEDIUM),
                report("83A", "07:10", CrowdingLevel.HIGH),
                report("83A", "07:40", CrowdingLevel.HIGH),
                report("83A", "09:40", CrowdingLevel.MEDIUM),
                report("17R", "13:00", CrowdingLevel.HIGH),
                report("17R", "13:20", CrowdingLevel.HIGH),
                report("17R", "17:00", CrowdingLevel.MEDIUM),
                report("17R", "19:00", CrowdingLevel.LOW),
                report("11R", "14:00", CrowdingLevel.MEDIUM),
                report("11R", "18:30", CrowdingLevel.LOW),
                report("83R", "13:30", CrowdingLevel.HIGH));
    }

    /** @return un avviso dimostrativo attivo all'istante indicato */
    public static ServiceAlert createDemoAlert(long nowMillis) {
        return new ServiceAlert(SEED_PREFIX + "alert-83A", "83A",
                "Lavori stradali su SS266 a Castel San Giorgio: rallentamenti lievi", 5, nowMillis);
    }

    // --- Linee con offset realistici e tracciati stradali reali OSRM -------------------------

    private static BusLine line11() {
        List<BusStop> stops = Arrays.asList(
                SA_CONCORDIA, SA_STAZIONE, SA_FRATTE, COPERCHIA,
                BARONISSI_CENTRO, CAMPUS_BARONISSI, LANCUSI, CAMPUS_FISCIANO);
        List<Integer> offsets = Arrays.asList(0, 4, 12, 18, 26, 29, 34, 38);
        return new BusLine("11A", "11", "Salerno → Fisciano (via Baronissi)", "#1565C0", 22,
                stops, offsets, PolylineDecoder.decode(POLY_11A));
    }

    private static BusLine line17() {
        List<BusStop> stops = Arrays.asList(SA_TORRIONE, SA_STAZIONE, SA_FRATTE, CAMPUS_FISCIANO);
        List<Integer> offsets = Arrays.asList(0, 5, 11, 24);
        return new BusLine("17A", "17", "Salerno → Fisciano (diretta)", "#D32F2F", 38,
                stops, offsets, PolylineDecoder.decode(POLY_17A));
    }

    private static BusLine line23() {
        List<BusStop> stops = Arrays.asList(
                BARONISSI_FS, BARONISSI_CENTRO, CAMPUS_BARONISSI, LANCUSI, CAMPUS_FISCIANO);
        List<Integer> offsets = Arrays.asList(0, 3, 7, 12, 17);
        return new BusLine("23A", "23", "Baronissi → Fisciano", "#2E7D32", 25,
                stops, offsets, PolylineDecoder.decode(POLY_23A));
    }

    private static BusLine line83() {
        List<BusStop> stops = Arrays.asList(
                NOCERA_INF, NOCERA_SUP, ROCCAPIEMONTE, CASTEL_SAN_GIORGIO,
                MERCATO_SAN_SEVERINO, CAMPUS_FISCIANO);
        List<Integer> offsets = Arrays.asList(0, 6, 13, 19, 27, 34);
        return new BusLine("83A", "83", "Nocera → Fisciano", "#7B1FA2", 32,
                stops, offsets, PolylineDecoder.decode(POLY_83A));
    }

    /** Genera la linea di ritorno invertendo fermate/offset e applicando la polyline direzionale di rientro. */
    private static BusLine reversed(BusLine line, List<GeoPoint> returnPath) {
        List<BusStop> stops = new ArrayList<>(line.getStops());
        Collections.reverse(stops);

        List<Integer> reversedOffsets = null;
        if (line.hasExplicitStopOffsets()) {
            List<Integer> src = line.getStopOffsetMinutes();
            int total = src.get(src.size() - 1);
            reversedOffsets = new ArrayList<>(src.size());
            for (int i = src.size() - 1; i >= 0; i--) {
                reversedOffsets.add(total - src.get(i));
            }
        }

        String id = line.getId().replace("A", "R");
        return new BusLine(id, line.getCode(), reversedName(line.getName()), line.getColorHex(),
                line.getAverageSpeedKmh(), stops, reversedOffsets, returnPath);
    }

    private static String reversedName(String name) {
        int arrow = name.indexOf(" → ");
        int detailStart = name.indexOf(" (");
        String suffix = detailStart >= 0 ? name.substring(detailStart) : "";
        String to = detailStart >= 0 ? name.substring(arrow + 3, detailStart) : name.substring(arrow + 3);
        return to + " → " + name.substring(0, arrow) + suffix;
    }

    // --- Helper ------------------------------------------------------------------------------

    private static BusStop stop(String id, String name, double lat, double lng) {
        return new BusStop(id, name, new GeoPoint(lat, lng));
    }

    private static void addTrips(List<ScheduledTrip> trips, String lineId, String first,
                                 String last, int headway, ServiceDays serviceDays) {
        for (int minute = parse(first); minute <= parse(last); minute += headway) {
            trips.add(new ScheduledTrip(tripId(lineId, minute), lineId, minute, serviceDays));
        }
    }

    private static CrowdingReport report(String lineId, String time, CrowdingLevel level) {
        int minute = parse(time);
        return new CrowdingReport(SEED_PREFIX + tripId(lineId, minute), lineId, minute, level, "");
    }

    private static String tripId(String lineId, int minute) {
        return String.format(Locale.ROOT, "%s-%02d%02d", lineId, minute / 60, minute % 60);
    }

    private static int parse(String hhmm) {
        String[] parts = hhmm.split(":");
        return Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]);
    }
}
