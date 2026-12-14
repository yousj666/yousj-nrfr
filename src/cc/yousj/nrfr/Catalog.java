package cc.yousj.nrfr;

import java.util.ArrayList;
import java.util.List;

/** 国家 / 运营商预设目录（MCC+MNC 为各运营商公开标准编码）。 */
public final class Catalog {

    public static final class Carrier {
        public final String regionCode; // ISO，如 JP
        public final String label;      // 展示名
        public final String spn;        // 写入系统的运营商名
        public final String shortName;  // PNN 短名
        public final String mccMnc;     // MCC+MNC

        Carrier(String regionCode, String label, String spn, String shortName, String mccMnc) {
            this.regionCode = regionCode;
            this.label = label;
            this.spn = spn;
            this.shortName = shortName;
            this.mccMnc = mccMnc;
        }
    }

    public static final class Region {
        public final String code;
        public final String zhName;

        Region(String code, String zhName) {
            this.code = code;
            this.zhName = zhName;
        }

        public String display() {
            return zhName + " (" + code + ")";
        }
    }

    public static final Region[] REGIONS = {
            new Region("US", "美国"),
            new Region("JP", "日本"),
            new Region("SG", "新加坡"),
            new Region("HK", "中国香港"),
            new Region("TW", "中国台湾"),
            new Region("GB", "英国"),
            new Region("KR", "韩国"),
            new Region("CA", "加拿大"),
            new Region("AU", "澳大利亚"),
            new Region("DE", "德国"),
            new Region("FR", "法国"),
            new Region("MY", "马来西亚"),
            new Region("TH", "泰国"),
            new Region("MO", "中国澳门"),
            new Region("CN", "中国"),
    };

    private static final Carrier[] CARRIERS = {
            // 美国
            new Carrier("US", "T-Mobile USA", "T-Mobile", "T-Mobile", "310260"),
            new Carrier("US", "AT&T Mobility", "AT&T", "AT&T", "310410"),
            new Carrier("US", "Verizon Wireless", "Verizon", "Verizon", "311480"),
            // 日本
            new Carrier("JP", "NTT docomo", "NTT docomo", "docomo", "44010"),
            new Carrier("JP", "SoftBank", "SoftBank", "SoftBank", "44020"),
            new Carrier("JP", "au by KDDI", "au", "au", "44051"),
            new Carrier("JP", "Rakuten Mobile", "Rakuten", "Rakuten", "44011"),
            // 新加坡
            new Carrier("SG", "Singtel", "Singtel", "Singtel", "52501"),
            new Carrier("SG", "StarHub", "StarHub", "StarHub", "52505"),
            new Carrier("SG", "M1", "M1", "M1", "52503"),
            // 中国香港
            new Carrier("HK", "中国移动香港", "CMHK", "CMHK", "45412"),
            new Carrier("HK", "香港电讯 CSL", "csl.", "csl", "45400"),
            new Carrier("HK", "SmarTone", "SmarTone", "SmarTone", "45406"),
            new Carrier("HK", "3 Hong Kong", "3HK", "3HK", "45403"),
            // 中国台湾
            new Carrier("TW", "中华电信", "Chunghwa Telecom", "CHT", "46692"),
            new Carrier("TW", "台湾大哥大", "Taiwan Mobile", "TWM", "46697"),
            new Carrier("TW", "远传电信", "FarEasTone", "FET", "46601"),
            // 英国
            new Carrier("GB", "EE", "EE", "EE", "23430"),
            new Carrier("GB", "Vodafone UK", "Vodafone UK", "Vodafone", "23415"),
            new Carrier("GB", "O2 UK", "O2 - UK", "O2", "23410"),
            new Carrier("GB", "Three UK", "3 UK", "3", "23420"),
            // 韩国
            new Carrier("KR", "SK Telecom", "SKTelecom", "SKT", "45005"),
            new Carrier("KR", "KT", "KT", "KT", "45008"),
            new Carrier("KR", "LG U+", "LG U+", "U+", "45006"),
            // 加拿大
            new Carrier("CA", "Rogers", "Rogers", "Rogers", "302720"),
            new Carrier("CA", "Bell", "Bell", "Bell", "302610"),
            new Carrier("CA", "Telus", "TELUS", "TELUS", "302220"),
            // 澳大利亚
            new Carrier("AU", "Telstra", "Telstra", "Telstra", "50501"),
            new Carrier("AU", "Optus", "Optus", "Optus", "50502"),
            new Carrier("AU", "Vodafone AU", "Vodafone AU", "Vodafone", "50503"),
            // 德国
            new Carrier("DE", "Telekom Deutschland", "Telekom.de", "Telekom", "26201"),
            new Carrier("DE", "Vodafone DE", "Vodafone.de", "Vodafone", "26202"),
            new Carrier("DE", "o2 DE", "o2 - de", "o2", "26203"),
            // 法国
            new Carrier("FR", "Orange FR", "Orange F", "Orange", "20801"),
            new Carrier("FR", "SFR", "SFR", "SFR", "20810"),
            new Carrier("FR", "Bouygues Telecom", "Bouygues Telecom", "Bouygues", "20820"),
            // 马来西亚
            new Carrier("MY", "Maxis", "Maxis", "Maxis", "50212"),
            new Carrier("MY", "CelcomDigi", "CelcomDigi", "Celcom", "50219"),
            new Carrier("MY", "U Mobile", "U Mobile", "UMobile", "50218"),
            // 泰国
            new Carrier("TH", "AIS", "AIS", "AIS", "52003"),
            new Carrier("TH", "TrueMove H", "TRUE-H", "TRUE-H", "52004"),
            new Carrier("TH", "dtac", "dtac", "dtac", "52005"),
            // 中国澳门
            new Carrier("MO", "CTM", "CTM", "CTM", "45501"),
            new Carrier("MO", "中国电信澳门", "CTMacau", "CTMacau", "45502"),
            new Carrier("MO", "3 Macau", "3 Macau", "3", "45503"),
            // 中国（还原参考 / 特殊用途）
            new Carrier("CN", "中国移动", "中国移动", "中国移动", "46000"),
            new Carrier("CN", "中国联通", "中国联通", "中国联通", "46001"),
            new Carrier("CN", "中国电信", "中国电信", "中国电信", "46003"),
    };

    public static List<Carrier> carriersOf(String regionCode) {
        List<Carrier> out = new ArrayList<>();
        for (Carrier c : CARRIERS) {
            if (c.regionCode.equals(regionCode)) out.add(c);
        }
        return out;
    }

    public static final class City {
        public final String regionCode;
        public final String name;
        public final double lat;
        public final double lon;
        public final String tz;

        City(String regionCode, String name, double lat, double lon, String tz) {
            this.regionCode = regionCode;
            this.name = name;
            this.lat = lat;
            this.lon = lon;
            this.tz = tz;
        }
    }

    public static final City[] CITIES = {
            new City("US", "洛杉矶", 34.0522, -118.2437, "America/Los_Angeles"),
            new City("US", "纽约", 40.7128, -74.0060, "America/New_York"),
            new City("JP", "东京", 35.6762, 139.6503, "Asia/Tokyo"),
            new City("JP", "大阪", 34.6937, 135.5023, "Asia/Tokyo"),
            new City("SG", "新加坡", 1.3521, 103.8198, "Asia/Singapore"),
            new City("HK", "香港", 22.3193, 114.1694, "Asia/Hong_Kong"),
            new City("TW", "台北", 25.0330, 121.5654, "Asia/Taipei"),
            new City("GB", "伦敦", 51.5074, -0.1278, "Europe/London"),
            new City("KR", "首尔", 37.5665, 126.9780, "Asia/Seoul"),
            new City("CA", "多伦多", 43.6532, -79.3832, "America/Toronto"),
            new City("AU", "悉尼", -33.8688, 151.2093, "Australia/Sydney"),
            new City("DE", "柏林", 52.5200, 13.4050, "Europe/Berlin"),
            new City("FR", "巴黎", 48.8566, 2.3522, "Europe/Paris"),
            new City("MY", "吉隆坡", 3.1390, 101.6869, "Asia/Kuala_Lumpur"),
            new City("TH", "曼谷", 13.7563, 100.5018, "Asia/Bangkok"),
            new City("MO", "澳门", 22.1987, 113.5439, "Asia/Macau"),
            new City("CN", "福州", 26.0745, 119.2965, "Asia/Shanghai"),
    };

    public static List<City> citiesOf(String regionCode) {
        List<City> out = new ArrayList<>();
        for (City c : CITIES) {
            if (c.regionCode.equals(regionCode)) out.add(c);
        }
        return out;
    }

    public static Region regionOf(String code) {
        for (Region r : REGIONS) if (r.code.equals(code)) return r;
        return null;
    }

    public static Carrier carrierOf(String mccMnc) {
        for (Carrier c : CARRIERS) if (c.mccMnc.equals(mccMnc)) return c;
        return null;
    }

    private Catalog() {}
}
