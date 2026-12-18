package com.nextify.blog.service.impl;

import com.nextify.blog.common.exception.BusinessException;
import com.nextify.blog.common.third.AMapComponent;
import com.nextify.blog.common.third.GlobalGeoWeatherComponent;
import com.nextify.blog.common.third.TripRegionResolver;
import com.nextify.blog.dto.TripHotelSearchRequest;
import com.nextify.blog.service.HotelPricingService;
import com.nextify.blog.vo.TripHotelSearchVO;
import com.nextify.blog.vo.TripHotelVO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
public class HotelPricingServiceImpl implements HotelPricingService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;

    /**
     * Curated district-level hotel recommendations across 12 major global travel cities (3 districts × 3 tiers).
     */
    private static final Map<String, Map<String, List<CuratedHotel>>> CURATED_CITY_HOTELS = new LinkedHashMap<>();

    static {
        registerCity("tokyo",
                List.of(
                        new CuratedHotel("tok-e1", "Tokyu Stay Shinjuku Eastside", "Shinjuku · Higashi-Shinjuku", "4.5", "Washer-dryer in rooms, steps from Shinjuku transit lines", 95),
                        new CuratedHotel("tok-e2", "Hotel Sardonyx Ueno", "Ueno · Okachimachi", "4.4", "Direct Keisei Skyliner access from Narita, vibrant market food", 82),
                        new CuratedHotel("tok-e3", "Sotetsu Fresa Inn Ginza-Nanachome", "Ginza · Shimbashi", "4.5", "Quiet downtown hub within walking distance of Tsukiji & Yurakucho", 98)
                ),
                List.of(
                        new CuratedHotel("tok-c1", "Hotel Groove Shinjuku", "Kabukicho · Shinjuku West", "4.6", "High-floor skyline views near direct airport bus & JR hub", 185),
                        new CuratedHotel("tok-c2", "Sequence Miyashita Park", "Shibuya · Jingumae", "4.7", "Rooftop park access connecting Shibuya, Cat Street & Harajuku", 195),
                        new CuratedHotel("tok-c3", "The Gate Hotel Kaminarimon", "Asakusa · Sumida River", "4.7", "Sensoji Temple views with relaxed traditional neighborhood vibe", 170)
                ),
                List.of(
                        new CuratedHotel("tok-l1", "Aman Tokyo", "Otemachi · Marunouchi", "4.9", "Serene sky sanctuary steps from Tokyo Station & Imperial Palace", 680),
                        new CuratedHotel("tok-l2", "Park Hyatt / Trunk Hotel Yoyogi", "Yoyogi Park · Tomigaya", "4.8", "Boutique luxury beside Yoyogi Park & Shibuya backstreets", 460),
                        new CuratedHotel("tok-l3", "Hoshinoya Tokyo", "Otemachi", "4.9", "Modern luxury ryokan with rooftop onsen in central Tokyo", 540)
                )
        );

        registerCity("kyoto",
                List.of(
                        new CuratedHotel("kyo-e1", "Piece Hostel Sanjo", "Kawaramachi · Sanjo", "4.7", "Design-forward budget stay steps from Nishiki Market & Pontocho", 78),
                        new CuratedHotel("kyo-e2", "Hotel Intergate Kyoto Shijo Shinmachi", "Shijo Karasuma", "4.6", "Complimentary evening lounge & effortless subway connectivity", 92),
                        new CuratedHotel("kyo-e3", "Sequence Kyoto Gojo", "Gojo · Karasuma", "4.5", "Minimalist rooms near Kamo River & Kyoto Station", 85)
                ),
                List.of(
                        new CuratedHotel("kyo-c1", "Ace Hotel Kyoto", "Karasuma Oike", "4.8", "Kengo Kuma architecture with courtyard cafes in central Kyoto", 215),
                        new CuratedHotel("kyo-c2", "Cross Hotel Kyoto", "Kawaramachi · Kamo River", "4.6", "Right between Gion geisha district and Nishiki Market dining", 165),
                        new CuratedHotel("kyo-c3", "The Blossom Kyoto", "Gojo", "4.7", "Calm residential pocket with traditional bathhouse, 1 stop to Kyoto Stn", 155)
                ),
                List.of(
                        new CuratedHotel("kyo-l1", "Park Hyatt Kyoto", "Higashiyama · Ninenzaka", "4.9", "Steps from Kiyomizu-dera overlooking Yasaka Pagoda at dawn", 580),
                        new CuratedHotel("kyo-l2", "The Ritz-Carlton Kyoto", "Kamogawa Riverfront", "4.9", "Riverside serenity with private garden suites near Pontocho", 520),
                        new CuratedHotel("kyo-l3", "Suiran Luxury Collection", "Arashiyama", "4.8", "Riverside retreat next to Bamboo Grove and Tenryu-ji", 470)
                )
        );

        registerCity("paris",
                List.of(
                        new CuratedHotel("par-e1", "Hotel Jeanne d'Arc Le Marais", "Le Marais · Place des Vosges", "4.5", "Charming cobblestone courtyard surrounded by bakeries & galleries", 125),
                        new CuratedHotel("par-e2", "CitizenM Paris Gare de Lyon", "Bastille · Seine East", "4.5", "Smart compact rooms with fast metro links across central Paris", 118),
                        new CuratedHotel("par-e3", "Hotel des Arts Montmartre", "Montmartre · Abbesses", "4.6", "Quiet hillside street near cafes and Sacre-Coeur", 120)
                ),
                List.of(
                        new CuratedHotel("par-c1", "Hotel Providence", "Canal Saint-Martin · Republique", "4.7", "Velvet-draped Parisian boutique stay near indie bistros", 230),
                        new CuratedHotel("par-c2", "Hotel Fabric", "Oberkampf · Bastille", "4.7", "Former textile factory in a lively walkable dining district", 215),
                        new CuratedHotel("par-c3", "Hotel Da Vinci & Spa", "Saint-Germain-des-Pres", "4.6", "Steps from the Louvre and Left Bank bookshops", 240)
                ),
                List.of(
                        new CuratedHotel("par-l1", "Le Bristol Paris", "Faubourg Saint-Honore", "4.9", "Iconic garden-courtyard palace minutes from Champs-Elysees", 690),
                        new CuratedHotel("par-l2", "Cheval Blanc Paris", "Pont Neuf · Louvre", "4.9", "Panoramic Seine views linking the Louvre and Notre-Dame", 750),
                        new CuratedHotel("par-l3", "Cour des Vosges", "Le Marais · Place des Vosges", "4.8", "Aristocratic mansion suite overlooking Paris's oldest square", 480)
                )
        );

        registerCity("london",
                List.of(
                        new CuratedHotel("lon-e1", "Hub by Premier Inn Soho", "Soho · Chinatown", "4.4", "Ultra-central compact stay walkable to West End & Covent Garden", 115),
                        new CuratedHotel("lon-e2", "Point A Hotel Shoreditch", "Shoreditch · Liverpool St", "4.3", "Vibrant street-food & coffee hub with fast East-West tube lines", 105),
                        new CuratedHotel("lon-e3", "Zedwell Piccadilly Circus", "Piccadilly · Leicester Sq", "4.2", "Cocoon-quiet rooms right in the heart of central London", 110)
                ),
                List.of(
                        new CuratedHotel("lon-c1", "The Hoxton, Holborn", "Holborn · Bloomsbury", "4.6", "Lively lobby workspace minutes from the British Museum & Covent Garden", 225),
                        new CuratedHotel("lon-c2", "Sea Containers London", "South Bank · Thames", "4.7", "Thames riverwalk doorstep connecting Tate Modern & Borough Market", 235),
                        new CuratedHotel("lon-c3", "The Pilgrm", "Paddington · Hyde Park", "4.6", "Warm Victorian townhouse 15 min from Heathrow Express & Hyde Park", 195)
                ),
                List.of(
                        new CuratedHotel("lon-l1", "Claridge's", "Mayfair", "4.9", "Art Deco Mayfair landmark steps from Bond Street & Hyde Park", 640),
                        new CuratedHotel("lon-l2", "The Savoy", "Strand · Covent Garden", "4.9", "Historic Thameside grandeur beside theatres and Somerset House", 590),
                        new CuratedHotel("lon-l3", "Ham Yard Hotel", "Soho · Piccadilly", "4.8", "Tucked-away courtyard sanctuary in bustling Soho", 490)
                )
        );

        registerCity("new york",
                List.of(
                        new CuratedHotel("nyc-e1", "Pod 39 Hotel", "Midtown East · Grand Central", "4.3", "Rooftop terrace 2 blocks from Grand Central subway hub", 130),
                        new CuratedHotel("nyc-e2", "Motto by Hilton Chelsea", "Chelsea · Flatiron", "4.4", "Micro-loft comfort near High Line & Eataly", 145),
                        new CuratedHotel("nyc-e3", "Arlo SoHo", "Hudson Square · SoHo", "4.5", "Courtyard garden steps from SoHo cast-iron streets & Tribeca", 155)
                ),
                List.of(
                        new CuratedHotel("nyc-c1", "The Ludlow Hotel", "Lower East Side", "4.7", "Industrial-chic skyline rooms near Chinatown & Katz's Deli", 260),
                        new CuratedHotel("nyc-c2", "Ace Hotel Brooklyn", "Boerum Hill · Brooklyn", "4.6", "Design haven near 11 subway lines & Brooklyn Bridge walks", 235),
                        new CuratedHotel("nyc-c3", "The Marlton Hotel", "Greenwich Village", "4.6", "Cozy historic fireplace lobby blocks from Washington Square Park", 250)
                ),
                List.of(
                        new CuratedHotel("nyc-l1", "Aman New York", "Fifth Avenue · Central Park", "4.9", "Flagship urban sanctuary steps from Central Park South", 850),
                        new CuratedHotel("nyc-l2", "The Mercer", "SoHo", "4.8", "Classic loft-style luxury in the heart of downtown SoHo", 590),
                        new CuratedHotel("nyc-l3", "1 Hotel Brooklyn Bridge", "DUMBO · Waterfront", "4.8", "Eco-luxury overlooking Manhattan skyline & Brooklyn Bridge Park", 490)
                )
        );

        registerCity("seoul",
                List.of(
                        new CuratedHotel("seo-e1", "Nine Tree Premier Myeongdong II", "Myeongdong · Euljiro", "4.6", "Quiet street beside Euljiro-3ga subway and street dining", 88),
                        new CuratedHotel("seo-e2", "RYSE Autograph Collection (Compact)", "Hongdae", "4.5", "Artsy youth culture & airport railroad AREX direct stop", 98),
                        new CuratedHotel("seo-e3", "Hotel28 Myeongdong", "Myeongdong Central", "4.5", "Cinema-inspired boutique stay walkable to palaces & markets", 92)
                ),
                List.of(
                        new CuratedHotel("seo-c1", "L7 Hongdae by LOTTE", "Hongdae · Yeonnam-dong", "4.6", "Rooftop pool & direct rail to Incheon, surrounded by indie cafes", 155),
                        new CuratedHotel("seo-c2", "Moxy Seoul Insadong", "Ikseon-dong · Jongno", "4.5", "Steps from Ikseon-dong hanok alleys & Gyeongbokgung Palace", 140),
                        new CuratedHotel("seo-c3", "Glad Gangnam COEX Center", "Gangnam · Samseong", "4.5", "Seamless subway access to Seongsu-dong and Garosu-gil", 148)
                ),
                List.of(
                        new CuratedHotel("seo-l1", "The Shilla Seoul", "Jangchung-dong · Namsan", "4.9", "Iconic Namsan hillside estate with sculpture park & pool", 390),
                        new CuratedHotel("seo-l2", "Four Seasons Hotel Seoul", "Gwanghwamun", "4.9", "Steps from Gyeongbokgung Palace and Cheonggyecheon Stream", 440),
                        new CuratedHotel("seo-l3", "Josun Palace Seoul", "Gangnam · Yeoksam", "4.8", "High-floor skyline dining & pool in upscale Gangnam", 410)
                )
        );

        registerCity("bangkok",
                List.of(
                        new CuratedHotel("bkk-e1", "Ibis Styles Bangkok Silom", "Silom · Sala Daeng", "4.5", "Fresh rooftop pool right between BTS Sala Daeng & MRT Silom", 58),
                        new CuratedHotel("bkk-e2", "ASAI Bangkok Chinatown", "Yaowarat · Chinatown", "4.7", "Steps from MRT Wat Mangkon & legendary night street food", 62),
                        new CuratedHotel("bkk-e3", "The Quarter Ari by UHG", "Ari · Phahonyothin", "4.6", "Leafy cafe neighborhood with sky pool and BTS Skytrain access", 55)
                ),
                List.of(
                        new CuratedHotel("bkk-c1", "The Standard, Bangkok Mahanakhon", "Sathorn · Chong Nonsi", "4.8", "Playful design icon connected directly to BTS Skytrain", 165),
                        new CuratedHotel("bkk-c2", "Sala Rattanakosin Bangkok", "Old City · Wat Arun Riverfront", "4.6", "Terrace dining staring straight across the river at Wat Arun", 145),
                        new CuratedHotel("bkk-c3", "Public House Bangkok", "Sukhumvit 31 · Phrom Phong", "4.6", "Social club-style boutique stay near Emsphere & Thonglor", 130)
                ),
                List.of(
                        new CuratedHotel("bkk-l1", "Mandarin Oriental, Bangkok", "Chao Phraya River", "4.9", "Legendary riverside oasis with private teak shuttle boats", 520),
                        new CuratedHotel("bkk-l2", "Capella Bangkok", "Charoenkrung Riverfront", "4.9", "All-suite riverfront sanctuary next to vibrant arts alleys", 580),
                        new CuratedHotel("bkk-l3", "The Siam Hotel", "Dusit Riverfront", "4.9", "Bill Bensley antique courtyard hideaway on the Chao Phraya", 490)
                )
        );

        registerCity("barcelona",
                List.of(
                        new CuratedHotel("bcn-e1", "Praktik Garden", "Eixample · Tetuan", "4.5", "Sunny terrace rooms walkable to Passeig de Gracia & Sagrada", 110),
                        new CuratedHotel("bcn-e2", "Musik Boutique Hotel", "El Born", "4.6", "Tucked near Palau de la Musica and Ciutadella Park", 105),
                        new CuratedHotel("bcn-e3", "Hotel Jazz", "Plaza Catalunya · Raval Edge", "4.6", "Rooftop plunge pool minutes from airport Aerobus & metro", 118)
                ),
                List.of(
                        new CuratedHotel("bcn-c1", "H10 Cubik", "Gothic Quarter · Via Laietana", "4.7", "Geometric design stay bridging El Born and Gothic lanes", 195),
                        new CuratedHotel("bcn-c2", "Casa Bonay", "Eixample · Gran Via", "4.6", "Local favorite with courtyard roastery & rooftop tapas", 185),
                        new CuratedHotel("bcn-c3", "Yurbban Passage Hotel & Spa", "El Born · Urquinaona", "4.7", "Quiet passage steps from Gaudí sites and beach avenues", 205)
                ),
                List.of(
                        new CuratedHotel("bcn-l1", "Mandarin Oriental, Barcelona", "Passeig de Gracia", "4.9", "Patricia Urquiola interiors steps from Casa Batllo", 490),
                        new CuratedHotel("bcn-l2", "El Palace Barcelona", "Gran Via · Eixample", "4.8", "Rooftop Diana Garden overlooking classic Barcelona blocks", 420),
                        new CuratedHotel("bcn-l3", "Hotel Arts Barcelona", "Barceloneta Waterfront", "4.8", "Seafront tower suites right beside the Mediterranean boardwalk", 450)
                )
        );

        registerCity("rome",
                List.of(
                        new CuratedHotel("rom-e1", "The Beehive", "Termini · Esquilino", "4.7", "Spotless eco-boutique base steps from Termini trains & Colosseum walk", 95),
                        new CuratedHotel("rom-e2", "Hotel Smeraldo", "Campo de' Fiori", "4.5", "Old-world terrace steps from Piazza Navona & Trastevere bridge", 115),
                        new CuratedHotel("rom-e3", "Generator Rome", "Monti Edge · Termini", "4.4", "Budget-friendly design base near Monti trattorias", 88)
                ),
                List.of(
                        new CuratedHotel("rom-c1", "The Fifteen Keys Hotel", "Monti", "4.8", "Ivy-clad townhouse in Rome's coolest artisan & wine bar village", 210),
                        new CuratedHotel("rom-c2", "Chapter Roma", "Regola · Jewish Ghetto", "4.7", "Walkable to Pantheon, Campo de' Fiori, and Trastevere", 220),
                        new CuratedHotel("rom-c3", "Donna Camilla Savelli", "Trastevere", "4.7", "Converted Borromini convent with tranquil hillside gardens", 195)
                ),
                List.of(
                        new CuratedHotel("rom-l1", "Hotel de Russie", "Piazza del Popolo · Spanish Steps", "4.9", "Secret terraced gardens linking Spanish Steps & Villa Borghese", 620),
                        new CuratedHotel("rom-l2", "Bulgari Hotel Roma", "Piazza Augusto Imperatore", "4.9", "Marble sanctuary minutes from Pantheon & Via Condotti", 780),
                        new CuratedHotel("rom-l3", "Hotel Eden", "Via Veneto · Borghese", "4.8", "Panoramic terrace dining above Rome's historic rooftops", 540)
                )
        );

        registerCity("singapore",
                List.of(
                        new CuratedHotel("sin-e1", "ST Signature Tanjong Pagar", "Tanjong Pagar · Chinatown", "4.4", "Smart co-living stay surrounded by hawker centers & MRT lines", 110),
                        new CuratedHotel("sin-e2", "Hotel G Singapore", "Bencoolen · Bugis", "4.3", "Walkable to National Museum, Orchard Road & Kampong Glam", 105),
                        new CuratedHotel("sin-e3", "KēSa House", "Keong Saik · Chinatown", "4.6", "Restored heritage shophouse steps from hip bars & Maxwell", 118)
                ),
                List.of(
                        new CuratedHotel("sin-c1", "The Warehouse Hotel", "Robertson Quay", "4.7", "1895 riverfront spice warehouse converted into an architectural gem", 230),
                        new CuratedHotel("sin-c2", "Mondrian Singapore Duxton", "Duxton Hill", "4.7", "Rooftop pool overlooking Chinatown heritage shophouses", 215),
                        new CuratedHotel("sin-c3", "Naumi Hotel Singapore", "City Hall · Raffles", "4.6", "Boutique sanctuary 8 minutes on foot from Marina Bay & Bugis", 195)
                ),
                List.of(
                        new CuratedHotel("sin-l1", "Raffles Singapore", "Beach Road · Civic District", "4.9", "Iconic colonial landmark of lush courtyards and butler suites", 690),
                        new CuratedHotel("sin-l2", "Marina Bay Sands", "Marina Bay", "4.8", "World-famous infinity sky pool overlooking Gardens by the Bay", 580),
                        new CuratedHotel("sin-l3", "Capella Singapore", "Sentosa Island", "4.9", "Rainforest villas minutes from quiet Palawan Beach coves", 620)
                )
        );

        registerCity("lisbon",
                List.of(
                        new CuratedHotel("lis-e1", "The Independente Suites & Terrace", "Principe Real · Bairro Alto", "4.5", "Miradouro views steps from historic tram routes & cafes", 95),
                        new CuratedHotel("lis-e2", "Browns Boutique Hotel", "Baixa · Chiado", "4.5", "Central flat walkable base linking Rossio & riverfront", 102),
                        new CuratedHotel("lis-e3", "Mama Shelter Lisboa", "Marques de Pombal Edge", "4.6", "Playful rooms and rooftop bar steps from Avenida metro", 98)
                ),
                List.of(
                        new CuratedHotel("lis-c1", "AlmaLusa Baixa/Chiado", "Praca do Municipio", "4.8", "Intimate townhouse square steps from Tagus river & tram 28", 195),
                        new CuratedHotel("lis-c2", "The Lumiares Hotel & Spa", "Bairro Alto", "4.7", "Rooftop bar overlooking Lisbon rooftops & São Jorge Castle", 210),
                        new CuratedHotel("lis-c3", "Memmo Alfama", "Alfama", "4.7", "Hidden red-tiled pool deck tucked inside Lisbon's oldest hillside", 185)
                ),
                List.of(
                        new CuratedHotel("lis-l1", "Four Seasons Hotel Ritz Lisbon", "Parque Eduardo VII", "4.9", "Rooftop running track with sweeping river and city vistas", 520),
                        new CuratedHotel("lis-l2", "Verride Palacio Santa Catarina", "Santa Catarina · Chiado", "4.9", "18th-century townhouse mansion overlooking the Tagus", 480),
                        new CuratedHotel("lis-l3", "Bairro Alto Hotel", "Chiado · Praca Camoes", "4.9", "Pritzker-winning restoration at the crossroads of Lisbon culture", 460)
                )
        );

        registerCity("osaka",
                List.of(
                        new CuratedHotel("osa-e1", "Hotel Hillarys Shinsaibashi", "Shinsaibashi · Dotonbori", "4.4", "Steps from Kuromon market & Neon canal dining", 78),
                        new CuratedHotel("osa-e2", "Sotetsu Fresa Inn Kitahama", "Kitahama · Nakanoshima", "4.5", "Quiet riverside financial quarter 15 min from Kyoto Keihan line", 72),
                        new CuratedHotel("osa-e3", "Hotel Forza Osaka Namba", "Dotonbori", "4.5", "Right above Dotonbori arcade for effortless late-night street food", 84)
                ),
                List.of(
                        new CuratedHotel("osa-c1", "Cross Hotel Osaka", "Shinsaibashi · Midosuji", "4.6", "Tree-lined boulevard entrance, 2-minute walk to Dotonbori", 145),
                        new CuratedHotel("osa-c2", "Zentis Osaka", "Dojimahama · Umeda", "4.7", "Calm riverside boutique stay ideal for Kyoto/Kobe day trips", 160),
                        new CuratedHotel("osa-c3", "OMO7 Osaka by Hoshino Resorts", "Shin-Imamiya", "4.7", "Expansive lawn garden with direct JR/Nankai airport express links", 150)
                ),
                List.of(
                        new CuratedHotel("osa-l1", "Conrad Osaka", "Nakanoshima", "4.9", "360-degree river skyline views halfway between Umeda and Namba", 420),
                        new CuratedHotel("osa-l2", "The St. Regis Osaka", "Honmachi · Midosuji", "4.8", "Skyline butler hospitality centered on Osaka's main subway spine", 390),
                        new CuratedHotel("osa-l3", "W Osaka", "Shinsaibashi · Midosuji", "4.7", "Tadao Ando black monolith facade above lively boutique blocks", 370)
                )
        );
    }

    private static void registerCity(
            String key,
            List<CuratedHotel> economy,
            List<CuratedHotel> comfort,
            List<CuratedHotel> luxury
    ) {
        Map<String, List<CuratedHotel>> tiers = new LinkedHashMap<>();
        tiers.put("economy", economy);
        tiers.put("comfort", comfort);
        tiers.put("luxury", luxury);
        CURATED_CITY_HOTELS.put(key, tiers);
    }

    @Resource
    private GlobalGeoWeatherComponent globalGeoWeatherComponent;
    @Resource
    private AMapComponent amapComponent;
    @Resource
    private TripRegionResolver tripRegionResolver;

    @Override
    public TripHotelSearchVO searchAndPredictHotels(TripHotelSearchRequest request) {
        if (request == null || !StringUtils.hasText(request.getDestination())) {
            throw new BusinessException(400, "Please enter a destination city");
        }

        String destination = request.getDestination().trim();
        if (destination.length() > 40) {
            destination = destination.substring(0, 40).trim();
        }
        int days = normalizeDays(request.getDays());
        int nights = Math.max(1, days - 1);
        LocalDate startDate = parseStartDate(request.getStartDate());
        LocalDate endDate = startDate.plusDays(nights);
        String hotelTier = normalizeTier(request.getHotelTier());
        String hotelKeyword = StringUtils.hasText(request.getHotelKeyword())
                ? request.getHotelKeyword().trim()
                : "";

        TripRegionResolver.ResolvedRegion resolved = tripRegionResolver.resolve(destination);
        if (resolved.isMainlandChina()) {
            return searchMainlandChinaHotels(
                    destination, resolved, days, nights, startDate, endDate, hotelTier, hotelKeyword
            );
        }

        boolean zh = resolved.isPreferChinese();
        SeasonProfile season = evaluateSeasonProfile(startDate, nights, zh);
        double cityFactor = resolveCityCostFactor(destination);
        int tierBase = resolveTierBasePrice(hotelTier);

        List<TripHotelVO> hotels = new ArrayList<>();

        if (StringUtils.hasText(hotelKeyword)) {
            List<GlobalGeoWeatherComponent.GlobalHotelRecord> liveMatches =
                    globalGeoWeatherComponent.searchHotels(destination, hotelKeyword);
            if (!liveMatches.isEmpty()) {
                for (int i = 0; i < Math.min(3, liveMatches.size()); i++) {
                    GlobalGeoWeatherComponent.GlobalHotelRecord rec = liveMatches.get(i);
                    int base = resolveLiveRecordPrice(rec, hotelTier, tierBase, cityFactor, i);
                    hotels.add(buildLiveHotelVo(rec, destination, nights, base, season, startDate, endDate,
                            zh ? "匹配酒店 · 步行/通勤便利锚点" : "Matched hotel · walkable area anchor"));
                }
            } else {
                int base = roundToFive((int) Math.round(tierBase * cityFactor));
                hotels.add(buildCustomHotelVo(destination, hotelKeyword, nights, base, season, startDate, endDate, zh));
            }
        } else {
            List<GlobalGeoWeatherComponent.GlobalHotelRecord> liveCandidates =
                    globalGeoWeatherComponent.searchHotels(destination, resolveTierQueryKeyword(hotelTier));
            if (!liveCandidates.isEmpty()) {
                for (int i = 0; i < Math.min(3, liveCandidates.size()); i++) {
                    GlobalGeoWeatherComponent.GlobalHotelRecord rec = liveCandidates.get(i);
                    int base = resolveLiveRecordPrice(rec, hotelTier, tierBase, cityFactor, i);
                    hotels.add(buildLiveHotelVo(rec, destination, nights, base, season, startDate, endDate, buildTierReason(hotelTier, rec.getArea(), zh)));
                }
            } else {
                List<CuratedHotel> curated = findCuratedHotels(destination, hotelTier);
                if (curated != null && !curated.isEmpty()) {
                    for (CuratedHotel ch : curated) {
                        hotels.add(buildCuratedHotelVo(ch, destination, nights, season, startDate, endDate));
                    }
                } else {
                    hotels.addAll(buildFallbackDistrictHotels(destination, hotelTier, tierBase, cityFactor, nights, season, startDate, endDate, zh));
                }
            }
        }

        return new TripHotelSearchVO(
                destination,
                startDate.format(DATE_FMT),
                days,
                nights,
                season.badge,
                season.tone,
                season.note,
                hotels,
                "global",
                "USD"
        );
    }

    private TripHotelSearchVO searchMainlandChinaHotels(
            String destination,
            TripRegionResolver.ResolvedRegion resolved,
            int days,
            int nights,
            LocalDate startDate,
            LocalDate endDate,
            String hotelTier,
            String hotelKeyword
    ) {
        String queryCity = StringUtils.hasText(resolved.getAmapCityQuery()) ? resolved.getAmapCityQuery() : destination;
        boolean zh = resolved.isPreferChinese();
        SeasonProfile season = evaluateChinaSeasonProfile(startDate, nights, zh);
        double cityFactor = resolveChinaCityCostFactor(queryCity);
        int tierBase = resolveChinaTierBasePrice(hotelTier);

        List<TripHotelVO> hotels = new ArrayList<>();
        if (StringUtils.hasText(hotelKeyword)) {
            List<AMapComponent.AmapPoiRecord> pois = amapComponent.searchHotels(queryCity, hotelKeyword);
            if (!pois.isEmpty()) {
                for (int i = 0; i < Math.min(3, pois.size()); i++) {
                    AMapComponent.AmapPoiRecord poi = pois.get(i);
                    int base = resolveChinaPoiPrice(poi, tierBase, cityFactor, i);
                    hotels.add(buildAmapHotelVo(poi, queryCity, nights, base, season,
                            zh ? "指定酒店 · 高德实景锚点" : "Matched stay · AMap verified anchor"));
                }
            } else {
                int base = roundToTen((int) Math.round(tierBase * cityFactor));
                hotels.add(buildCustomChinaHotelVo(destination, queryCity, hotelKeyword, nights, base, season, zh));
            }
        } else {
            List<AMapComponent.AmapPoiRecord> pois = amapComponent.searchHotels(queryCity, resolveChinaTierQueryKeyword(hotelTier));
            if (!pois.isEmpty()) {
                for (int i = 0; i < Math.min(3, pois.size()); i++) {
                    AMapComponent.AmapPoiRecord poi = pois.get(i);
                    int base = resolveChinaPoiPrice(poi, tierBase, cityFactor, i);
                    hotels.add(buildAmapHotelVo(poi, queryCity, nights, base, season,
                            buildChinaTierReason(hotelTier, poi.getArea(), zh)));
                }
            } else {
                hotels.addAll(buildChinaFallbackDistrictHotels(destination, queryCity, hotelTier, tierBase, cityFactor, nights, season, zh));
            }
        }

        return new TripHotelSearchVO(
                destination,
                startDate.format(DATE_FMT),
                days,
                nights,
                season.badge,
                season.tone,
                season.note,
                hotels,
                "cn",
                "CNY"
        );
    }

    private List<CuratedHotel> findCuratedHotels(String destination, String hotelTier) {
        String lower = destination.toLowerCase();
        String matchedKey = null;
        if (lower.contains("tokyo")) matchedKey = "tokyo";
        else if (lower.contains("kyoto")) matchedKey = "kyoto";
        else if (lower.contains("paris")) matchedKey = "paris";
        else if (lower.contains("london")) matchedKey = "london";
        else if (lower.contains("new york") || lower.equals("nyc")) matchedKey = "new york";
        else if (lower.contains("seoul")) matchedKey = "seoul";
        else if (lower.contains("bangkok")) matchedKey = "bangkok";
        else if (lower.contains("barcelona")) matchedKey = "barcelona";
        else if (lower.contains("rome") || lower.contains("roma")) matchedKey = "rome";
        else if (lower.contains("singapore")) matchedKey = "singapore";
        else if (lower.contains("lisbon") || lower.contains("lisboa")) matchedKey = "lisbon";
        else if (lower.contains("osaka")) matchedKey = "osaka";

        if (matchedKey == null) {
            return null;
        }
        Map<String, List<CuratedHotel>> tierMap = CURATED_CITY_HOTELS.get(matchedKey);
        return tierMap != null ? tierMap.getOrDefault(hotelTier, tierMap.get("comfort")) : null;
    }

    private TripHotelVO buildCuratedHotelVo(
            CuratedHotel ch,
            String destination,
            int nights,
            SeasonProfile season,
            LocalDate startDate,
            LocalDate endDate
    ) {
        int predicted = Math.max(45, roundToFive((int) Math.round(ch.baseUsd * season.multiplier)));
        return new TripHotelVO(
                ch.id,
                ch.name,
                ch.area,
                ch.area + ", " + destination,
                null,
                ch.rating,
                ch.baseUsd,
                predicted,
                nights,
                predicted * nights,
                season.badge,
                season.tone,
                season.multiplier,
                ch.reason,
                "curated",
                null,
                null,
                buildGoogleMapsUrl(destination, ch.name),
                buildBookingUrl(destination, ch.name, startDate, endDate),
                "global",
                "USD"
        );
    }

    private TripHotelVO buildLiveHotelVo(
            GlobalGeoWeatherComponent.GlobalHotelRecord rec,
            String destination,
            int nights,
            int basePrice,
            SeasonProfile season,
            LocalDate startDate,
            LocalDate endDate,
            String reason
    ) {
        int predicted = Math.max(45, roundToFive((int) Math.round(basePrice * season.multiplier)));
        String area = StringUtils.hasText(rec.getArea()) ? rec.getArea() : destination + " Center";
        return new TripHotelVO(
                StringUtils.hasText(rec.getId()) ? rec.getId() : "gp-" + Math.abs(rec.getName().hashCode()),
                rec.getName(),
                area,
                StringUtils.hasText(rec.getAddress()) ? rec.getAddress() : area,
                rec.getLocation(),
                StringUtils.hasText(rec.getRating()) ? rec.getRating() : "4.6",
                basePrice,
                predicted,
                nights,
                predicted * nights,
                season.badge,
                season.tone,
                season.multiplier,
                reason,
                "google-places",
                null,
                null,
                buildGoogleMapsUrl(destination, rec.getName()),
                buildBookingUrl(destination, rec.getName(), startDate, endDate),
                "global",
                "USD"
        );
    }

    private TripHotelVO buildCustomHotelVo(
            String destination,
            String hotelName,
            int nights,
            int basePrice,
            SeasonProfile season,
            LocalDate startDate,
            LocalDate endDate,
            boolean zh
    ) {
        int predicted = Math.max(45, roundToFive((int) Math.round(basePrice * season.multiplier)));
        return new TripHotelVO(
                "custom-" + Math.abs(hotelName.hashCode()),
                hotelName,
                zh ? destination + " · 自选区域" : destination + " · Selected Stay",
                hotelName,
                null,
                "Custom",
                basePrice,
                predicted,
                nights,
                predicted * nights,
                season.badge,
                season.tone,
                season.multiplier,
                zh ? "已锁定为行程锚点，每日路线将围绕此片区动线串联" : "Locked as your trip anchor — daily stops cluster around this area",
                "custom",
                null,
                null,
                buildGoogleMapsUrl(destination, hotelName),
                buildBookingUrl(destination, hotelName, startDate, endDate),
                "global",
                "USD"
        );
    }

    private List<TripHotelVO> buildFallbackDistrictHotels(
            String destination,
            String hotelTier,
            int tierBase,
            double cityFactor,
            int nights,
            SeasonProfile season,
            LocalDate startDate,
            LocalDate endDate,
            boolean zh
    ) {
        String tierSuffix = zh
                ? switch (hotelTier) {
            case "economy" -> "精选轻居";
            case "luxury" -> "奢华甄选";
            default -> "品质设计酒店";
        }
                : switch (hotelTier) {
            case "economy" -> "Smart Stay";
            case "luxury" -> "Signature Collection";
            default -> "Boutique Hotel";
        };
        String[][] presets = zh
                ? new String[][]{
                {destination + " 市中心枢纽 · " + tierSuffix, "市中心交通枢纽", "交通最省时，周边咖啡与夜宵选择丰富"},
                {destination + " 老城历史街区 · " + tierSuffix, "历史人文核心区", "步行直达地标景点与街区老店"},
                {destination + " 滨水艺术片区 · " + tierSuffix, "滨水休闲片区", "氛围松弛安静，适合晚间散步与看景"}
        }
                : new String[][]{
                {destination + " City Center · Transit Hub " + tierSuffix, "Downtown & Central Transit", "Fastest transit links and walkable morning coffee spots"},
                {destination + " Historic Quarter · Old Town " + tierSuffix, "Historic Center", "Step straight into heritage lanes, local bistros, and evening strolls"},
                {destination + " Waterfront & Arts District · Quiet " + tierSuffix, "Waterfront & Arts District", "Calm residential rhythm with scenic waterfront paths"}
        };
        List<TripHotelVO> list = new ArrayList<>();
        for (int i = 0; i < presets.length; i++) {
            int offset = (i == 0 ? 0 : (i == 1 ? -10 : 15));
            int base = Math.max(50, roundToFive((int) Math.round(tierBase * cityFactor) + offset));
            int predicted = Math.max(50, roundToFive((int) Math.round(base * season.multiplier)));
            list.add(new TripHotelVO(
                    "est-" + i,
                    presets[i][0],
                    presets[i][1],
                    presets[i][1] + ", " + destination,
                    null,
                    "4.7",
                    base,
                    predicted,
                    nights,
                    predicted * nights,
                    season.badge,
                    season.tone,
                    season.multiplier,
                    presets[i][2],
                    "estimate",
                    null,
                    null,
                    buildGoogleMapsUrl(destination, presets[i][1]),
                    buildBookingUrl(destination, destination, startDate, endDate),
                    "global",
                    "USD"
            ));
        }
        return list;
    }

    private TripHotelVO buildAmapHotelVo(
            AMapComponent.AmapPoiRecord poi,
            String queryCity,
            int nights,
            int basePrice,
            SeasonProfile season,
            String reason
    ) {
        int predicted = Math.max(120, roundToTen((int) Math.round(basePrice * season.multiplier)));
        String area = StringUtils.hasText(poi.getArea()) ? poi.getArea() : queryCity + "核心区";
        return new TripHotelVO(
                StringUtils.hasText(poi.getId()) ? poi.getId() : "amap-" + Math.abs(poi.getName().hashCode()),
                poi.getName(),
                area,
                StringUtils.hasText(poi.getAddress()) ? poi.getAddress() : area,
                poi.getLocation(),
                StringUtils.hasText(poi.getRating()) ? poi.getRating() : "4.6",
                basePrice,
                predicted,
                nights,
                predicted * nights,
                season.badge,
                season.tone,
                season.multiplier,
                reason,
                "amap",
                buildAmapUrl(queryCity, poi.getName()),
                buildCtripUrl(queryCity, poi.getName()),
                null,
                null,
                "cn",
                "CNY"
        );
    }

    private TripHotelVO buildCustomChinaHotelVo(
            String destination,
            String queryCity,
            String hotelName,
            int nights,
            int basePrice,
            SeasonProfile season,
            boolean zh
    ) {
        int predicted = Math.max(120, roundToTen((int) Math.round(basePrice * season.multiplier)));
        return new TripHotelVO(
                "custom-cn-" + Math.abs(hotelName.hashCode()),
                hotelName,
                zh ? destination + " · 自选区域" : destination + " · Selected Stay",
                hotelName,
                null,
                zh ? "自选" : "Custom",
                basePrice,
                predicted,
                nights,
                predicted * nights,
                season.badge,
                season.tone,
                season.multiplier,
                zh ? "已锁定为行程锚点，每日路线将围绕此片区动线规划" : "Locked as your trip anchor — daily routes cluster around this area",
                "custom",
                buildAmapUrl(queryCity, hotelName),
                buildCtripUrl(queryCity, hotelName),
                null,
                null,
                "cn",
                "CNY"
        );
    }

    private List<TripHotelVO> buildChinaFallbackDistrictHotels(
            String destination,
            String queryCity,
            String hotelTier,
            int tierBase,
            double cityFactor,
            int nights,
            SeasonProfile season,
            boolean zh
    ) {
        String tierSuffix = zh
                ? switch (hotelTier) {
            case "economy" -> "精选轻居";
            case "luxury" -> "奢华甄选";
            default -> "品质设计酒店";
        }
                : switch (hotelTier) {
            case "economy" -> "Smart Stay";
            case "luxury" -> "Signature Collection";
            default -> "Boutique Hotel";
        };
        String[][] presets = zh
                ? new String[][]{
                {destination + " 市中心地铁枢纽 · " + tierSuffix, "市中心商圈", "地铁换乘最方便，早茶与夜宵步行可达"},
                {destination + " 老街人文片区 · " + tierSuffix, "历史风貌街区", "推门即老城烟火气，串联主要景点不绕路"},
                {destination + " 滨水公园片区 · " + tierSuffix, "滨水休闲区", "环境安静舒心，适合带家人或情侣慢节奏度假"}
        }
                : new String[][]{
                {destination + " Central Metro Hub · " + tierSuffix, "Downtown Core", "Fastest subway access and lively evening dining streets"},
                {destination + " Historic Quarter · " + tierSuffix, "Old Town District", "Steps from heritage alleys, local teahouses, and landmarks"},
                {destination + " Waterfront District · " + tierSuffix, "Riverside Quiet Zone", "Calm residential pace with scenic evening promenades"}
        };
        List<TripHotelVO> list = new ArrayList<>();
        for (int i = 0; i < presets.length; i++) {
            int offset = (i == 0 ? 0 : (i == 1 ? -30 : 50));
            int base = Math.max(130, roundToTen((int) Math.round(tierBase * cityFactor) + offset));
            int predicted = Math.max(130, roundToTen((int) Math.round(base * season.multiplier)));
            list.add(new TripHotelVO(
                    "est-cn-" + i,
                    presets[i][0],
                    presets[i][1],
                    presets[i][1] + " · " + destination,
                    null,
                    "4.7",
                    base,
                    predicted,
                    nights,
                    predicted * nights,
                    season.badge,
                    season.tone,
                    season.multiplier,
                    presets[i][2],
                    "estimate",
                    buildAmapUrl(queryCity, presets[i][1]),
                    buildCtripUrl(queryCity, destination),
                    null,
                    null,
                    "cn",
                    "CNY"
            ));
        }
        return list;
    }

    private int resolveChinaPoiPrice(
            AMapComponent.AmapPoiRecord poi,
            int tierBase,
            double cityFactor,
            int index
    ) {
        if (poi.getCost() != null && poi.getCost() >= 100 && poi.getCost() <= 5000) {
            return roundToTen((int) Math.round(poi.getCost()));
        }
        return Math.max(130, roundToTen((int) Math.round(tierBase * cityFactor) + (index - 1) * 30));
    }

    private String resolveChinaTierQueryKeyword(String hotelTier) {
        return switch (hotelTier) {
            case "economy" -> "快捷酒店";
            case "luxury" -> "五星级酒店";
            default -> "品质酒店";
        };
    }

    private String buildChinaTierReason(String hotelTier, String area, boolean zh) {
        String loc = StringUtils.hasText(area) ? area : (zh ? "核心商圈" : "city center");
        if (zh) {
            return switch (hotelTier) {
                case "economy" -> "高德真实锚点 · 位于「" + loc + "」，性价比高且交通便利";
                case "luxury" -> "高德真实锚点 · 位于「" + loc + "」，服务与住行体验出众";
                default -> "高德真实锚点 · 位于「" + loc + "」，口碑稳定且逛吃顺路";
            };
        }
        return switch (hotelTier) {
            case "economy" -> "AMap verified stay in " + loc + " with smart value & transit access";
            case "luxury" -> "AMap verified luxury stay in " + loc + " with prime service";
            default -> "AMap verified stay in " + loc + " for walkable exploration";
        };
    }

    private double resolveChinaCityCostFactor(String city) {
        if (city == null) return 1.0;
        if (city.contains("北京") || city.contains("上海") || city.contains("深圳") || city.contains("三亚")) {
            return 1.35;
        }
        if (city.contains("杭州") || city.contains("广州") || city.contains("厦门") || city.contains("南京")
                || city.contains("苏州") || city.contains("成都")) {
            return 1.15;
        }
        if (city.contains("贵阳") || city.contains("南宁") || city.contains("兰州") || city.contains("哈尔滨")
                || city.contains("长春") || city.contains("洛阳") || city.contains("景德镇")) {
            return 0.85;
        }
        return 1.0;
    }

    private int resolveChinaTierBasePrice(String tier) {
        return switch (tier) {
            case "economy" -> 220;
            case "luxury" -> 1100;
            default -> 460;
        };
    }

    private SeasonProfile evaluateChinaSeasonProfile(LocalDate startDate, int nights, boolean zh) {
        double sumMultiplier = 0.0;
        boolean hasGoldenWeek = false;
        boolean hasSpringFestival = false;
        boolean hasSummer = false;
        boolean hasWeekend = false;

        for (int i = 0; i < nights; i++) {
            LocalDate d = startDate.plusDays(i);
            int m = d.getMonthValue();
            int day = d.getDayOfMonth();
            DayOfWeek dow = d.getDayOfWeek();

            double mult = 1.0;
            if ((m == 10 && day >= 1 && day <= 7) || (m == 5 && day >= 1 && day <= 5)) {
                mult = 1.65;
                hasGoldenWeek = true;
            } else if ((m == 1 && day >= 25) || (m == 2 && day <= 15)) {
                mult = 1.55;
                hasSpringFestival = true;
            } else if ((m == 7) || (m == 8 && day <= 25)) {
                mult = 1.28;
                hasSummer = true;
            } else if (dow == DayOfWeek.FRIDAY || dow == DayOfWeek.SATURDAY) {
                mult = 1.18;
                hasWeekend = true;
            }
            sumMultiplier += mult;
        }

        double avg = Math.round((sumMultiplier / nights) * 100.0) / 100.0;
        if (hasGoldenWeek) {
            return new SeasonProfile(
                    avg,
                    zh ? "黄金周大促溢价" : "Holiday Peak",
                    "high",
                    zh ? "日期覆盖五一/国庆黄金周，热门房源通常上浮 55%–80%，建议尽早锁定"
                            : "Dates span China holiday peak — rates typically rise 55%–80%. Book early."
            );
        }
        if (hasSpringFestival) {
            return new SeasonProfile(
                    avg,
                    zh ? "春节旺季上浮" : "Spring Festival Peak",
                    "high",
                    zh ? "处于春节出行高峰区间，酒店价格较平日上浮约 50% 左右"
                            : "Spring Festival travel window — rates run ~50% above off-peak baseline."
            );
        }
        if (hasSummer) {
            return new SeasonProfile(
                    avg,
                    zh ? "暑期亲子旺季" : "Summer Peak",
                    "warm",
                    zh ? "暑期热门旅游档期，房源较紧张、每晚约上浮 25%–30%"
                            : "High summer demand — nightly rates typically run 25%–30% higher."
            );
        }
        if (hasWeekend) {
            return new SeasonProfile(
                    avg,
                    zh ? "周末小幅上浮" : "Weekend Uplift",
                    "warm",
                    zh ? "包含周五/周六晚间，房价比工作日略高约 18%"
                            : "Includes Friday/Saturday nights — rates typically run ~18% higher."
            );
        }
        return new SeasonProfile(
                avg,
                zh ? "平日高性价比" : "Off-Peak Value",
                "calm",
                zh ? "工作日淡季窗口，房间选择充裕、价格处于友好区间"
                        : "Mid-week off-peak dates — ample room availability and favorable nightly rates."
        );
    }

    private int resolveLiveRecordPrice(
            GlobalGeoWeatherComponent.GlobalHotelRecord rec,
            String hotelTier,
            int tierBase,
            double cityFactor,
            int index
    ) {
        if (rec.getPriceLevel() != null) {
            int levelBase = switch (rec.getPriceLevel()) {
                case 1 -> 85;
                case 2 -> 155;
                case 3 -> 285;
                case 4 -> 460;
                default -> tierBase;
            };
            return roundToFive((int) Math.round(levelBase * cityFactor + (index - 1) * 10));
        }
        return Math.max(55, roundToFive((int) Math.round(tierBase * cityFactor) + (index - 1) * 12));
    }

    private String resolveTierQueryKeyword(String hotelTier) {
        return switch (hotelTier) {
            case "economy" -> "budget boutique hotel city center";
            case "luxury" -> "5 star luxury hotel";
            default -> "4 star boutique hotel central";
        };
    }

    private String buildTierReason(String hotelTier, String area, boolean zh) {
        String loc = StringUtils.hasText(area) ? area : (zh ? "市中心" : "the city center");
        if (zh) {
            return switch (hotelTier) {
                case "economy" -> "位于" + loc + "的高性价比落脚点，地铁/公交接驳方便";
                case "luxury" -> "位于" + loc + "的高端酒店，位置与服务体验俱佳";
                default -> "位于" + loc + "的高分口碑酒店，适合步行串联周边玩法";
            };
        }
        return switch (hotelTier) {
            case "economy" -> "Smart value stay in " + loc + " with easy transit access";
            case "luxury" -> "Upscale service and prime location in " + loc;
            default -> "Well-reviewed base in " + loc + " for walkable exploration";
        };
    }

    private SeasonProfile evaluateSeasonProfile(LocalDate startDate, int nights, boolean zh) {
        double sumMultiplier = 0.0;
        boolean hasMajorHoliday = false;
        boolean hasSpringPeak = false;
        boolean hasSummerPeak = false;
        boolean hasWeekend = false;

        for (int i = 0; i < nights; i++) {
            LocalDate d = startDate.plusDays(i);
            int m = d.getMonthValue();
            int day = d.getDayOfMonth();
            DayOfWeek dow = d.getDayOfWeek();

            double mult = 1.0;
            if ((m == 12 && day >= 23) || (m == 1 && day <= 3)) {
                mult = 1.85;
                hasMajorHoliday = true;
            } else if ((m == 3 && day >= 28) || (m == 4 && day <= 12) || (m == 5 && day >= 1 && day <= 5)) {
                mult = 1.45;
                hasSpringPeak = true;
            } else if ((m == 7) || (m == 8 && day <= 25)) {
                mult = 1.32;
                hasSummerPeak = true;
            } else if (dow == DayOfWeek.FRIDAY || dow == DayOfWeek.SATURDAY) {
                mult = 1.20;
                hasWeekend = true;
            }
            sumMultiplier += mult;
        }

        double avg = Math.round((sumMultiplier / nights) * 100.0) / 100.0;
        if (hasMajorHoliday) {
            return new SeasonProfile(
                    avg,
                    zh ? "圣诞跨年高峰" : "Holiday Peak",
                    "high",
                    zh ? "日期跨越年末节假日，房价通常上浮 70%–100%，建议尽早预订"
                            : "Dates span major year-end holidays — rates typically rise 70%–100%. Book early."
            );
        }
        if (hasSpringPeak) {
            return new SeasonProfile(
                    avg,
                    zh ? "春季出行旺季" : "Peak Season",
                    "high",
                    zh ? "处于春季旅游高峰窗口，酒店价格通常高于基准 35%–50%"
                            : "Peak spring travel window — hotel rates typically run 35%–50% above baseline."
            );
        }
        if (hasSummerPeak) {
            return new SeasonProfile(
                    avg,
                    zh ? "暑期旅游旺季" : "Summer Peak",
                    "warm",
                    zh ? "暑期高需求档期，每晚房费通常较平日上浮 25%–35%"
                            : "High summer demand — nightly rates typically run 25%–35% higher than off-peak."
            );
        }
        if (hasWeekend) {
            return new SeasonProfile(
                    avg,
                    zh ? "周末小幅上浮" : "Weekend Uplift",
                    "warm",
                    zh ? "包含周五/周六晚间，价格通常比工作日高约 20%"
                            : "Includes Friday/Saturday nights — rates typically run ~20% higher than weekdays."
            );
        }
        return new SeasonProfile(
                avg,
                zh ? "平日高性价比" : "Off-Peak Value",
                "calm",
                zh ? "工作日错峰出行，房源充足且价格更友好"
                        : "Mid-week off-peak dates — ample room availability and favorable nightly rates."
        );
    }

    private double resolveCityCostFactor(String destination) {
        String d = destination.toLowerCase();
        if (d.contains("tokyo") || d.contains("london") || d.contains("paris")
                || d.contains("new york") || d.equals("nyc") || d.contains("zurich")
                || d.contains("singapore") || d.contains("sydney") || d.contains("san francisco")
                || d.contains("amsterdam") || d.contains("hong kong") || d.contains("venice")
                || d.contains("rome") || d.contains("geneva") || d.contains("milan")) {
            return 1.35;
        }
        if (d.contains("kyoto") || d.contains("osaka") || d.contains("seoul")
                || d.contains("barcelona") || d.contains("lisbon") || d.contains("berlin")
                || d.contains("melbourne") || d.contains("taipei") || d.contains("prague")
                || d.contains("vienna") || d.contains("madrid") || d.contains("shanghai")
                || d.contains("beijing") || d.contains("toronto") || d.contains("vancouver")) {
            return 1.05;
        }
        if (d.contains("bangkok") || d.contains("chiang mai") || d.contains("bali")
                || d.contains("hanoi") || d.contains("ho chi minh") || d.contains("kuala lumpur")
                || d.contains("mexico city") || d.contains("istanbul") || d.contains("budapest")
                || d.contains("chengdu") || d.contains("chongqing") || d.contains("xi'an") || d.contains("penang")) {
            return 0.72;
        }
        return 1.0;
    }

    private int resolveTierBasePrice(String tier) {
        return switch (tier) {
            case "economy" -> 85;
            case "luxury" -> 340;
            default -> 165;
        };
    }

    private String normalizeTier(String tier) {
        if (!StringUtils.hasText(tier)) {
            return "comfort";
        }
        String t = tier.trim().toLowerCase();
        if ("economy".equals(t) || "luxury".equals(t)) {
            return t;
        }
        return "comfort";
    }

    private int normalizeDays(Integer rawDays) {
        if (rawDays == null) {
            return 3;
        }
        return Math.max(1, Math.min(7, rawDays));
    }

    private LocalDate parseStartDate(String raw) {
        if (StringUtils.hasText(raw)) {
            try {
                return LocalDate.parse(raw.trim(), DATE_FMT);
            } catch (Exception ignored) {
                // ignore invalid date string
            }
        }
        return LocalDate.now().plusDays(3);
    }

    private int roundToFive(int val) {
        return Math.max(45, ((val + 2) / 5) * 5);
    }

    private int roundToTen(int val) {
        return Math.max(100, ((val + 5) / 10) * 10);
    }

    private String buildAmapUrl(String city, String name) {
        String q = URLEncoder.encode((city + " " + name).trim(), StandardCharsets.UTF_8);
        return "https://uri.amap.com/search?keyword=" + q;
    }

    private String buildCtripUrl(String city, String name) {
        String q = URLEncoder.encode((city + " " + name).trim(), StandardCharsets.UTF_8);
        return "https://hotels.ctrip.com/hotels/list?keyword=" + q;
    }

    private String buildGoogleMapsUrl(String city, String name) {
        String q = URLEncoder.encode((name + ", " + city).trim(), StandardCharsets.UTF_8);
        return "https://www.google.com/maps/search/?api=1&query=" + q;
    }

    private String buildBookingUrl(String city, String name, LocalDate checkin, LocalDate checkout) {
        String ss = URLEncoder.encode((name + " " + city).trim(), StandardCharsets.UTF_8);
        return "https://www.booking.com/searchresults.html?ss=" + ss
                + "&checkin=" + checkin.format(DATE_FMT)
                + "&checkout=" + checkout.format(DATE_FMT);
    }

    private record CuratedHotel(String id, String name, String area, String rating, String reason, int baseUsd) {
    }

    private static class SeasonProfile {
        final double multiplier;
        final String badge;
        final String tone;
        final String note;

        SeasonProfile(double multiplier, String badge, String tone, String note) {
            this.multiplier = multiplier;
            this.badge = badge;
            this.tone = tone;
            this.note = note;
        }
    }
}
