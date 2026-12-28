package lv.tezaurs.tip.corpus.dto;

import org.springframework.web.util.UriComponentsBuilder;

// Corpora advertised by https://korpuss.lv/search
public enum Corpus {
    LVK2022("LVK2022", "LVK2022"),
    TIMEKLIS("timeklis", "Tīmeklis2007"),
    LVK2018("LVK2018", "LVK2018"),
    UDLV_LVTB("udlv_lvtb", "UDLV-LVTB"),
    LRK2013("LRK2013", "LRK2013"),
    LILA_LV("LILA_LV", "LiLa"),
    MULA("mula", "MuLa2012", Host.KORPUSS, "lc"),
    MULA2022("MuLa2022", "MuLa2022", Host.KORPUSS, "lc"),
    LAVA("lava", "LaVA"),
    VIDUSSKOLU_DIKTATI("vidusskolu_diktati", "Pārspriedumi"),
    SAEIMA("saeima", "Saeima"),
    SENIE_UNICODE("senie_unicode", "Senie", Host.KORPUSS, "lc,translit_lc"),
    RAINIS("rainis", "Rainis"),
    EMUARI("emuari", "Emuāri"),
    BAROMETRS("barometrs", "Barometrs"),
    SUBTITRI("subtitri", "Subtitri"),
    COMMONCRAWL("CommonCrawl", "Tīmeklis2020"),
    LAT_SEN_ROM("lat_sen_rom", "LatSenRom", Host.LNB),
    PANDEMIJAS_DIENASGRAMATAS("pandemijas_dienasgramatas", "PanDi", Host.NOSKETCH_LNB),
    SIEVIESU_ISPROZA("sieviesu_isproza", "ĪsprozaS", Host.LNB),
    DISERTACIJAS("disertacijas", "Disertācijas"),
    LIKUMI("likumi", "Likumi"),
    VIKIPEDIJA("Vikipedija", "Vikipēdija"),
    LVMED("LVMED", "LVMED"),
    ZINAS("zinas", "Ziņas"),
    LATVIESU_AVIZES_20220928("latviesu_avizes_20220928", "LAvīzes", Host.NOSKETCH_LNB),
    KAROGS("karogs", "Karogs", Host.LNB),
    LITERATURA_MAKSLA("literatura_maksla", "LitMāksla", Host.LNB),
    COMMON_VOICE_LV("common_voice_lv", "BalsuTalka"),
    COMMON_VOICE_LTG("common_voice_ltg", "BolsuTolka", Host.KORPUSS, "lc"),
    LATE_SARUNAS("late_sarunas", "LATE-sarunas"),
    LATE_MEDIJI("late_mediji", "LATE-mediji"),
    CINA("cina", "Cīņa", Host.LNB),
    PADOMJU_JAUNATNE("padomju_jaunatne", "Jaunatne", Host.NOSKETCH_LNB),
    MULAR("mular", "MuLaR", Host.KORPUSS, "word"),
    SATORI_PUNCTUM("satori-punctum", "Satori-Punctum", Host.KORPUSS, "word"),
    FONLATE("fonlate", "fonLATE"),
    AUTOBIO("autobio", "AutoBio"),
    LPT_TEIKAS("lpt_teikas", "LPT-teikas"),
    LATVJU_DAINAS("latvju_dainas", "Latvju-dainas"),
    LATVJU_DAINAS_LTG("latvju_dainas_ltg", "Latvju-dainas-ltg", Host.KORPUSS, "lc"),
    TVITEDIENS("tvitediens", "Tvitēdiens");

    private static final class Host {
        static final String KORPUSS = "nosketch.korpuss.lv";
        static final String LNB = "korpuss.lnb.lv";
        static final String NOSKETCH_LNB = "nosketch.lnb.lv";
    }

    public final String corpusId;
    public final String label;
    public final String apiUrl;
    private final String browserUrl;
    public final String references;
    public final String[] searchAttributes;

    Corpus(String corpusId, String label) {
        this(corpusId, label, Host.KORPUSS);
    }

    Corpus(String corpusId, String label, String host) {
        this(corpusId, label, host, "lc,lemma_lc");
    }

    Corpus(String corpusId, String label, String host, String searchAttributes) {
        this.corpusId = corpusId;
        this.label = label;
        this.browserUrl = "https://" + host + "/";
        this.apiUrl = browserUrl + "bonito/run.cgi";
        this.searchAttributes = searchAttributes.split(",");
        this.references = switch (corpusId) {
            case "LVK2022", "LVK2018" -> "doc.reference,doc.id,doc.section";
            case "timeklis" -> "doc.file";
            case "mula" -> "doc.author,doc.source,doc.published,doc.title";
            case "MuLa2022" -> "doc.author,doc.year,doc.issue,doc.title";
            case "barometrs" -> "doc.year,doc.article_title,doc.date";
            case "disertacijas" -> "doc.year,doc.title,doc.field,doc.type,doc.url";
            case "emuari" -> "doc.author,doc.title,doc.source,doc.published";
            case "likumi" -> "doc.legislator,doc.title,doc.date,doc.url";
            case "rainis" -> "doc.source,doc.title";
            case "saeima" -> "doc.date,doc.name,doc.category";
            case "subtitri" -> "doc.title,doc.date";
            case "CommonCrawl" -> "doc.source,doc.filename";
            case "Vikipedija" -> "doc.title,doc.url";
            case "zinas" -> "doc.title,doc.publish_time,doc.url";
            case "pandemijas_dienasgramatas" -> "doc.creator,doc.firstDate,doc.lastDate";
            case "latviesu_avizes_20220928" -> "doc.title,doc.dateIssued,doc.issueNumber,doc.page";
            case "padomju_jaunatne", "cina", "karogs", "literatura_maksla" ->
                    "doc.author,doc.title,doc.dateIssued,doc.issueNumber,doc.page";
            case "sieviesu_isproza" -> "doc.creator,doc.title,doc.dateIssued";
            case "lat_sen_rom" -> "doc.creator,doc.workTitle,doc.firstEdition,doc.publicationDate";
            case "satori-punctum" -> "doc.ref,doc.url,doc.year";
            case "autobio" -> "doc.title,doc.year_from,doc.year_to";
            case "lpt_teikas" -> "doc.title,doc.section";
            case "udlv_lvtb" -> "doc.id,p.id,s.id";
            case "latvju_dainas", "latvju_dainas_ltg" -> "doc.id,doc.section";
            case "tvitediens" -> "doc.year,doc.date,doc.url";
            default -> "doc";
        };
    }

    public String exampleUrl(long tokenNumber) {
        String query = UriComponentsBuilder.newInstance()
                .queryParam("corpname", corpusId)
                .queryParam("queryselector", "cql")
                .queryParam("tab", "advanced")
                .queryParam("cql", "[#" + tokenNumber + "]")
                .queryParam("viewmode", "sen")
                .queryParam("showresults", 1)
                .build().encode().toUriString();
        return browserUrl + "#concordance" + query;
    }
}
