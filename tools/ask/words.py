"""The words that fill the patterns. Generic words follow KEYWORDS in Categories.kt: coffee is Eating out, power is Bills.

A thing with no category of its own, like the gym or the barber, is a name, and Daftar looks for it in the payments.
"""

CATEGORY = {
    "Groceries": {
        "ar": "الجزار|الفرارجي|المخبز|الألبان|التموين|طلبات البيت|مشتريات البيت|البقالة|السوبر ماركت|السوبرماركت|الماركت|الخضار|الخضار والفاكهة|الفاكهة|اللحمة|الفراخ|العيش|طلبات البيت من السوبر ماركت|البقال",
        "en": "food shopping|the butcher|the bakery|milk and eggs|household shopping|groceries|the supermarket|supermarket runs|vegetables|fruit and veg|meat|chicken|bread|the weekly shop",
        "franco": "talabat el beet|el gazzar|el baqala|el khodar wel fakha|el ba2ala|el supermarket|el khodar|el la7ma|el ferakh|el 3eesh|el market|el fakha"},
    "Eating out": {
        "ar": "الحلويات|السندوتشات|البيتزا|الوجبات السريعة|القعدات بره|العصاير|الأكل|المطاعم|القهوة|الأكل بره|الغدا|العشا|الفطار|الكافيهات|الشاي والقهوة|المطاعم والكافيهات|الدليفري|الأكل الجاهز",
        "en": "takeaway|fast food|pizza|sandwiches|desserts|drinks out|eating out|food|restaurants|coffee|cafes|lunch|dinner|breakfast|food delivery|dining out|restaurants and cafes|coffees",
        "franco": "el sandwitchat|el 7alaweyat|el pizza|el gahez|el akl|el mata3em|el 2ahwa|el ghada|el 3asha|el cafeat|el delivery|el akl barra|el fetar"},
    "Transport": {
        "ar": "التنقلات|القطارات|باص الشغل|الموقف|المواصلات|التاكسي|التاكسيات|المترو|الميكروباص|الأتوبيس|القطر|الركنة|الجراج|التوكتوك|المشاوير",
        "en": "public transport|commuting|train tickets|bus fares|transport|taxis|the metro|parking|buses|the train|getting around|cabs|rides|the garage",
        "franco": "el tana2olat|el bus|el rakna|el mowaslat|el taxi|el metro|el microbas|el parking|el garage|el mashaweer|el 2atr"},
    "Fuel": {
        "ar": "تموين العربية|البنزينة|البنزين|الوقود|السولار|بنزين العربية|تفويل العربية",
        "en": "filling the tank|gasoline|fuel|gas for the car|petrol|filling up the car|diesel|car fuel",
        "franco": "tafweel el 3arabeya|el banzina|el banzeen|el benzin|banzeen el 3arabeya|el solar"},
    "Bills": {
        "ar": "فواتير البيت|عداد الكهربا|فاتورة النور|الفواتير|الكهربا|المياه|الغاز|فاتورة الكهربا|فاتورة المياه|فاتورة الغاز|الكهرباء|النور والمياه|كارت الكهربا",
        "en": "the utility bills|gas and electricity|heating|bills|electricity|water|the gas bill|the electricity bill|the water bill|utilities|household bills|power",
        "franco": "fawateer el beet|el kahraba wel mayya|el fawateer|el kahraba|el mayya|el ghaz|fatoret el kahraba|fatoret el mayya|el nour"},
    "Phone and internet": {
        "ar": "الرصيد والباقات|الراوتر|خط الموبايل|شحن الرصيد|النت|الموبايل والنت|شحن الموبايل|باقة النت|باقة الموبايل|الإنترنت|كروت الشحن|فاتورة النت|فاتورة الموبايل|الشحن",
        "en": "my phone|mobile top-ups|my data plan|broadband|phone and internet|the internet|mobile data|my phone bill|the wifi|top-ups|phone recharges|the internet bill|mobile credit",
        "franco": "el ba2at|khat el mobile|el router|el net|sha7n el mobile|ba2et el net|el internet|fatoret el mobile|el sha7n"},
    "Home": {
        "ar": "السكن|المفروشات|الأجهزة المنزلية|الصيانة في البيت|السباكة|الإيجار|إيجار الشقة|البيت|الأثاث|العفش|السباك|الكهربائي|نضافة البيت|فرش الشقة|تصليحات البيت",
        "en": "housing|home appliances|home stuff|decor|plumbing|rent|the rent|the house|furniture|the plumber|the flat|cleaning the house|home repairs|the apartment",
        "franco": "el sakan|tasli7at el beet|el aghza|el egar|egar el sha2a|el beit|el 3afsh|el sabbak|el asas"},
    "Shopping": {
        "ar": "اللبس الجديد|الموضة|الملابس|الأحذية|الهدوم|اللبس|الجزم|الشوبينج|التسوق|الشنط|المشتريات الأونلاين|لبس الشتا|هدوم العيد",
        "en": "fashion|sneakers|dresses|jackets|shopping|clothes|shoes|online shopping|new clothes|bags|outfits",
        "franco": "el malabes|el shoes|el hdoom|el hodoom|el lebs|el gezam|el shopping|el shonat"},
    "Health": {
        "ar": "الصحة|المعمل|جلسات العلاج|الفيتامينات|الروشتة|الأدوية|الدوا|الدكتور|الصيدليات|التحاليل|المستشفى|العيادة|دكتور السنان|الكشف|العلاج|الأشعة",
        "en": "medical stuff|vitamins|prescriptions|physiotherapy|blood tests|medicine|the doctor|doctors|the pharmacy|healthcare|the hospital|lab tests|my health|the clinic|doctor visits",
        "franco": "el se7a|el 3eyada|el vitamins|el adweya|el dakatra|el doctor|el saydaleya|el ta7aleel|el mostashfa|el dawa"},
    "Education": {
        "ar": "الدراسة|المدرسين|السناتر|الكلية|الكورسات|المدرسة|مصاريف المدرسة|الجامعة|الكتب|الدروس الخصوصية|التعليم|مصاريف الجامعة|السنتر",
        "en": "tutoring|classes|textbooks|college|school|tuition|courses|university fees|books|education|school fees|online courses|private lessons",
        "franco": "el dros|el koleya|el derasa|el courses|el madrasa|el gam3a|el kotob|masareef el gam3a|el ta3leem"},
    "Entertainment": {
        "ar": "الخروج|الملاهي|الحفلات|البلايستيشن كافيه|السينما|الخروجات والسينما|الألعاب|الترفيه|المسرح|البولينج|الفسح",
        "en": "concerts|going out|theme parks|cinema tickets|the cinema|movies|games|entertainment|video games|bowling|the theatre|fun",
        "franco": "el 7aflat|el khorog|el malahy|el cinema|el al3ab|el tarfeeh|el bowling|el fosa7"},
    "Subscriptions": {
        "ar": "الخدمات الشهرية|الاشتراكات|الاشتراكات الشهرية|اشتراكات التطبيقات|اشتراكات البرامج",
        "en": "streaming services|recurring subscriptions|subscriptions|my subscriptions|monthly subscriptions|app subscriptions",
        "franco": "el eshterakat|eshterakat el apps|el eshterakat el shahreya"},
    "Travel": {
        "ar": "الرحلات|الإجازة|الشاليه|السفر|الطيران|تذاكر الطيران|الفنادق|السفريات|المصيف|حجز الفندق",
        "en": "my trip|the vacation|airfare|travel|flights|hotels|trips|plane tickets|holidays|hotel bookings|vacations",
        "franco": "el re7lat|el fondo2|el safar|el tayaran|el fanade2|tazaker el tayaran|el masyaf"},
    "Gifts and charity": {
        "ar": "التبرع|هدايا العيد|الهدايا|الصدقات|الزكاة|التبرعات|الهدايا والصدقات|هدايا أعياد الميلاد",
        "en": "giving|gifts for people|gifts|charity|donations|presents|birthday presents|zakat|gifts and charity",
        "franco": "el tabaro3|el gifts|el hadaya|el sada2at|el zakah|el tabaro3at"},
    "People": {
        "ar": "التحويلات للناس|الناس|الأشخاص|الفلوس اللي بحولها للناس",
        "en": "people|transfers to people|sending money to people",
        "franco": "el nas|el ta7weelat lel nas"},
    "Bank fees": {
        "ar": "مصاريف الكارت|رسوم التحويل|رسوم البنك|عمولات البنك|المصاريف البنكية|الرسوم البنكية|عمولة التحويل",
        "en": "account fees|the bank's fees|bank fees|bank charges|transfer fees|card fees|commissions",
        "franco": "rosoom el ta7weel|rosoom el bank|3omolat el bank|masareef el bank"},
    "Other": {
        "ar": "الحاجات التانية|تصنيف أخرى", "en": "the other category|other stuff", "franco": "el 7agat el tanya"},
}

# Some names are only in the test questions, so that copying a new one is tested. TEST_ONLY in make_questions.py has them.
SHOPS = {
    "en": "Uber|Careem|Talabat|Carrefour|Seoudi|Amazon|Noon|Jumia|IKEA|Zara|KFC|McDonald's|Starbucks|Cilantro|Costa|"
          "Netflix|Spotify|Kazyon|BIM|Spinneys|Gourmet|Vodafone|Orange|Etisalat|WE|Shell|Mobil|TotalEnergies|Decathlon|"
          "H&M|B.TECH|Raya|El Ezaby|Seif|Vezeeta|Udemy|VOX|PlayStation|Steam|Shahid|YouTube Premium|ChatGPT|GitHub|"
          "EgyptAir|Airbnb|Hyperone|Breadfast|elmenus|Cook Door|Bazooka|Buffalo Burger|Pizza Hut|Dunkin|inDrive|Swvl|"
          "Didi|Fawry|Miniso|Temu|Shein|Gold's Gym|Rabbit|Metro Market|Beano's|Cinnabon|Papa John's|iCloud|Google One|"
          "Coursera|LC Waikiki|Max Fashion|Town Team|Diwan|Booking.com|Flynas|Watch It|Bosta|Paymob|Mrsool|TBS|"
          "Koshary El Tahrir|Kheir Zaman|Fathalla|Ragab Sons|Virgin Megastore|2B|Tradeline|Etoile|Concrete|"
          "Bershka|Stradivarius|Mango|Defacto|Puma|Skechers|Xiaomi|Apple|Canva|Notion|Audible|Disney+|OSN|Deezer|Agoda|Trip.com|Nile Air|"
          "Go Bus|Blue Bus|Wuzzuf|Khazna|Valu|Sympl|Halan|Tamara|Nola|Tseppas|La Poire|Coldstone|Baskin Robbins|Krispy Kreme|Wendy's|Subway|"
          "Lucille's|Sizzler|Holmes Burger|Mori Sushi|Crave|Paul|Left Bank|Kazouza|Mince|Willy's|Second Cup|Espresso Lab|30 North|Dina Farms|"
          "Isis Pharmacy|Roshdy Pharmacy|Al Borg Lab|Cleopatra Hospital|British Council|Berlitz|Kidzania|Point 90|Smouha Club|Saudi German",
    "ar": "أوبر|كريم|طلبات|كارفور|سعودي|أمازون|نون|جوميا|ايكيا|زارا|كنتاكي|ماك|ماكدونالدز|ستاربكس|سيلانترو|كوستا|نتفليكس|"
          "سبوتيفاي|كازيون|بيم|سبينيس|جورميه|فودافون|أورانج|اتصالات|وي|شل|موبيل|توتال|ديكاتلون|بي تك|راية|العزبي|سيف|فيزيتا|"
          "فوكس|بلايستيشن|شاهد|مصر للطيران|هايبر وان|بريدفاست|كوك دور|بازوكا|بافلو برجر|بيتزا هت|دانكن|إندرايف|سويفل|ديدي|"
          "فوري|ميني سو|تيمو|شي إن|رابيت|مترو ماركت|بينوز|سينابون|كشري التحرير|خير زمان|فتح الله|رجب|ديوان|تاون تيم|"
          "بلبن|لابوار|العبد|قويدر|البيك|أبو شقرة|أبو طارق|الشبراوي|جاد|مؤمن|طيبات|واتش ات|بيرشكا|مانجو|ديفاكتو|بوما|شاومي|آبل|"
          "جو باص|بلو باص|فاليو|حالا|تسيباس|نولا|كريسبي كريم|صب واي|موري سوشي|بول|سكند كب|صيدلية رشدي|معمل البرج|مستشفى كليوباترا|"
          "مستشفى السلام|عيادة النور|صيدلية الشفاء|سوبر ماركت الهدى|مخبز الأمل|جزارة الحاج أحمد|مكتبة سمير|مطعم الفيشاوي|كافيه ريش|"
          "محل أبو علي|عطارة حراز|حلواني العبد|أولاد رجب|فرغلي|زهران|عمر أفندي|التوحيد والنور|سنتر شاهين|راديو شاك|ابن حميدو|قصر الكبابجي",
    "franco": "Uber|Careem|Talabat|Carrefour|Amazon|Noon|Jumia|Ikea|Zara|KFC|Mac|Starbucks|Cilantro|Costa|Netflix|Spotify|"
              "Kazyon|Bim|Spinneys|Vodafone|Orange|We|Total|Decathlon|B.tech|El Ezaby|Seif|Vezeeta|Steam|Shahid|Breadfast|"
              "Cook Door|Bazooka|Buffalo Burger|Pizza Hut|inDrive|Swvl|Didi|Fawry|Temu|Shein|Rabbit|Koshary El Tahrir|B.laban|"
              "Gad|Mo2men|El Abd|Bershka|Defacto|Puma|Xiaomi|Go Bus|Blue Bus|Valu|Halan|Tseppas|Nola|Subway|Second Cup|Awlad Ragab|Omar Effendi|El Borg|"
              "Saydaleyet Roshdy|Abo Tarek|El Shabrawy|Abo Shakra|Koshary Hend|Mat3am El Hoda|Cafe Riche",
}
# What a verb can go with: a ride, an order of food, something bought in a shop, something cancelled.
SORTS = {
    "ride": {"en": "Uber|Careem|inDrive|Swvl|Didi", "ar": "أوبر|كريم|إندرايف|سويفل|ديدي", "franco": "Uber|Careem|inDrive|Swvl|Didi"},
    "food": {"en": "Talabat|KFC|McDonald's|Starbucks|Cilantro|Costa|elmenus|Cook Door|Bazooka|Buffalo Burger|Pizza Hut|Dunkin|Breadfast|"
                   "Rabbit|Mrsool|Beano's|Cinnabon|Papa John's|TBS|Koshary El Tahrir",
             "ar": "طلبات|كنتاكي|ماك|ستاربكس|سيلانترو|كوستا|كوك دور|بازوكا|بافلو برجر|بيتزا هت|دانكن|بريدفاست|رابيت|كشري التحرير|بلبن|لابوار|أبو طارق|"
                   "الشبراوي|جاد|مؤمن|البيك",
             "franco": "Talabat|KFC|Mac|Starbucks|Cilantro|Costa|Cook Door|Bazooka|Buffalo Burger|Pizza Hut|Breadfast|Koshary El Tahrir|B.laban|Gad|Mo2men"},
    "shop": {"en": "Carrefour|Seoudi|Amazon|Noon|Jumia|IKEA|Zara|Kazyon|BIM|Spinneys|Gourmet|Decathlon|H&M|B.TECH|Raya|Miniso|Temu|Shein|LC Waikiki|"
                   "Max Fashion|Town Team|Diwan|Kheir Zaman|Virgin Megastore|2B|Tradeline|El Ezaby",
             "ar": "كارفور|سعودي|أمازون|نون|جوميا|ايكيا|زارا|كازيون|بيم|سبينيس|جورميه|ديكاتلون|بي تك|راية|ميني سو|تيمو|شي إن|خير زمان|ديوان|تاون تيم|العزبي",
             "franco": "Carrefour|Amazon|Noon|Jumia|Ikea|Zara|Kazyon|Bim|Spinneys|Decathlon|B.tech|Temu|Shein|El Ezaby"},
    "sub": {"en": "Netflix|Spotify|YouTube Premium|ChatGPT|iCloud|Shahid|Google One|GitHub", "ar": "نتفليكس|سبوتيفاي|شاهد|بلايستيشن", "franco": "Netflix|Spotify|Shahid"},
}
PEOPLE = {
    "en": "Sara|Mohamed|Mona|Youssef|Mum|Huda|Omar|Nour|Khaled|Ali|Dad|Karim|Salma|Mahmoud|my brother|Tarek|Yasmine|Mariam|"
          "Mostafa|my sister|Hana|Amr|Laila|Ziad|Farida|the landlord|Marwan|Heba|Hassan|Ibrahim|Mai|Reem|Walid|Ola|Seif|Malak|Adam|"
          "Ayman|Noha|Passant|my wife|my husband|my cousin|the doorman|the cleaner|my roommate|Uncle Samir|Aunt Nadia",
    "ar": "سارة|محمد|منى|يوسف|ماما|هدى|عمر|نور|خالد|علي|بابا|كريم|سلمى|محمود|أخويا|طارق|ياسمين|مريم|مصطفى|أختي|هنا|عمرو|ليلى|"
          "زياد|فريدة|مروان|هبة|أم محمد|عم سيد|أستاذ سامي|صاحب الشقة|البواب|حسن|إبراهيم|مي|ريم|وليد|علا|ملك|آدم|أيمن|نهى|بسنت|"
          "مراتي|جوزي|ابن عمي|عمتي|عم حسين|الحاج أحمد|دكتور عادل|باسم|رامي|جنى|لينا|سيف الدين|زميلي|جدتي",
    "franco": "Sara|Mohamed|Mona|Youssef|mama|Hoda|Omar|Nour|Khaled|Ali|baba|Karim|Salma|Mahmoud|a5oya|Tarek|Yasmin|Mariam|"
              "Mostafa|o5ty|Hana|Amr|Laila|Ziad|Farida|Marwan|Heba|el bawab|Hassan|Ibrahim|Reem|Walid|Ola|Malak|Adam|Ayman|Noha|Bassem|"
              "Ramy|Lina|3am Hussein|merati|ebn 3amy",
}
THINGS = {
    "en": "gym|barber|nursery|laundry|cigarettes|flowers|cat food|hairdresser|car wash|insurance|car repairs|pets|dry cleaning|"
          "vape|stationery|swimming lessons|padel|the mechanic|printing|toys|football|the club|massage|nails|makeup|skincare|dog food|the babysitter|"
          "ironing|shisha|camping gear|tyres|batteries|photography|the accountant|moving|bike repairs|art supplies",
    "ar": "الجيم|الحلاق|الحضانة|المغسلة|السجاير|الورد|أكل القطط|الكوافير|غسيل العربية|التأمين|الميكانيكي|النادي|المكوجي|البادل|"
          "الدراي كلين|السايس|الجمعية|السمسار|التصوير|لعب الأطفال|الشيشة|تصليح العربية|المانيكير|الميكب|الكورة|المحامي|الجليسة|"
          "التشطيب|الكاوتش|الزيت والفلتر|البطارية|حمام السباحة|الرخصة|المخالفات|أدوات الرسم|أكل الكلب|البقشيش|الخياطة|النقل",
    "franco": "el gym|el 7alla2|el 7adana|el maghsala|el sagayer|el ward|el coiffeur|el ta2meen|el mikaniki|el nady|el makwagy|"
              "el padel|el gam3eya|el shisha|el kora|el make up|el kawetsh|el rokhsa|el mokhalfat|el mohamy|el te2sheesh|el nails|el battareya",
}

MASCULINE = set((  # for Arabic verbs that have to agree
    "السوبر ماركت|السوبرماركت|الماركت|الخضار|العيش|الأكل|الأكل بره|الغدا|العشا|الفطار|الدليفري|الأكل الجاهز|التاكسي|المترو|"
    "الميكروباص|الأتوبيس|القطر|الجراج|التوكتوك|البنزين|الوقود|السولار|بنزين العربية|الغاز|كارت الكهربا|النت|شحن الموبايل|الإنترنت|"
    "الشحن|الإيجار|إيجار الشقة|البيت|الأثاث|العفش|السباك|الكهربائي|فرش الشقة|اللبس|الشوبينج|التسوق|لبس الشتا|الدوا|الدكتور|"
    "دكتور السنان|الكشف|العلاج|التعليم|السنتر|الترفيه|المسرح|البولينج|السفر|الطيران|المصيف|حجز الفندق|"
    "الجيم|الحلاق|الورد|أكل القطط|الكوافير|غسيل العربية|التأمين|الميكانيكي|النادي|المكوجي|البادل|الدراي كلين|السايس|السمسار|التصوير|"
    "المانيكير|الميكب|المحامي|التشطيب|الكاوتش|الزيت والفلتر|أكل الكلب|البقشيش|النقل|حمام السباحة|"
    "محمد|يوسف|عمر|خالد|علي|بابا|كريم|محمود|أخويا|طارق|مصطفى|عمرو|زياد|مروان|عم سيد|أستاذ سامي|صاحب الشقة|البواب|"
    "حسن|إبراهيم|وليد|آدم|أيمن|جوزي|ابن عمي|عم حسين|الحاج أحمد|دكتور عادل|باسم|رامي|سيف الدين|زميلي").split("|"))

MONTHS = {
    "ar": ["يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"],
    "en": ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November",
           "December"],
    "franco": ["yanayer", "febrayer", "mares", "abril", "mayo", "yonyo", "yolyo", "aghostos", "september", "october",
               "november", "december"],
}
WEEKDAYS = {  # from Saturday
    "ar": ["السبت", "الحد", "الاتنين", "التلات", "الأربع", "الخميس", "الجمعة"],
    "en": ["Saturday", "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday"],
    "franco": ["el sabt", "el 7ad", "el etneen", "el talat", "el arba3", "el khamees", "el gom3a"],
}
COUNTS_AR = {2: "", 3: "تلات", 4: "أربع", 5: "خمس", 6: "ست", 7: "سبع", 8: "تمن", 9: "تسع", 10: "عشر"}

# Each way to say a period: how it follows a verb, how it follows a noun when that differs, and what it means.
FIXED = {
    "ar": [
        ("النهارده", "", "today"), ("النهاردة", "", "today"), ("انهارده", "", "today"), ("اليوم", "", "today"),
        ("امبارح", "", "yesterday"), ("إمبارح", "", "yesterday"), ("مبارح", "", "yesterday"),
        ("أول امبارح", "", "2 days ago"), ("أول إمبارح", "", "2 days ago"),
        ("الأسبوع ده", "", "this week"), ("الأسبوع دا", "", "this week"), ("من أول الأسبوع", "أول الأسبوع لحد دلوقتي", "this week"),
        ("في الأسبوع الحالي", "الأسبوع الحالي", "this week"), ("من السبت لحد النهارده", "", "this week"),
        ("الأسبوع اللي فات", "", "last week"), ("الأسبوع الماضي", "", "last week"), ("الأسبوع اللي عدى", "", "last week"),
        ("الأسبوع اللي قبل اللي فات", "", "2 weeks ago"),
        ("الشهر ده", "", "this month"), ("الشهر دا", "", "this month"), ("في الشهر الحالي", "الشهر الحالي", "this month"),
        ("من واحد في الشهر", "", "this month"), ("خلال الشهر ده", "", "this month"), ("الشهر ده لحد النهارده", "", "this month"),
        ("الشهر اللي فات", "", "last month"), ("الشهر الماضي", "", "last month"), ("الشهر اللي عدى", "", "last month"),
        ("في الشهر اللي فات", "الشهر اللي فات", "last month"), ("طول الشهر اللي فات", "", "last month"),
        ("الشهر اللي قبل اللي فات", "", "2 months ago"),
        ("السنة دي", "", "this year"), ("السنادي", "", "this year"), ("من أول السنة", "أول السنة لحد دلوقتي", "this year"),
        ("من يناير لحد دلوقتي", "", "this year"), ("في السنة دي", "السنة دي", "this year"),
        ("السنة اللي فاتت", "", "last year"), ("السنة الماضية", "", "last year"), ("في السنة اللي فاتت", "السنة اللي فاتت", "last year"),
        ("من يوم ما بدأت أسجل", "", "all time"), ("من الأول خالص", "", "all time"), ("في المجمل من أول ما نزلت البرنامج", "", "all time"),
        ("على مدار كل الوقت", "كل الوقت", "all time"), ("طول الفترة اللي مسجلها", "", "all time"),
        ("آخر شهرين", "", "last 2 months"), ("في آخر شهرين", "آخر شهرين", "last 2 months"), ("آخر أسبوعين", "", "last 2 weeks"),
        ("آخر سنتين", "", "last 2 years"), ("آخر يومين", "", "last 2 days"),
    ],
    "en": [
        ("today", "", "today"), ("so far today", "", "today"), ("yesterday", "", "yesterday"),
        ("the day before yesterday", "", "2 days ago"), ("two days ago", "", "2 days ago"), ("3 days ago", "", "3 days ago"),
        ("this week", "", "this week"), ("this week so far", "", "this week"), ("since the start of the week", "", "this week"),
        ("last week", "", "last week"), ("the week before last", "", "2 weeks ago"),
        ("this month", "", "this month"), ("so far this month", "", "this month"), ("in the current month", "the current month", "this month"),
        ("since the 1st", "", "this month"), ("month to date", "", "this month"),
        ("last month", "", "last month"), ("in the previous month", "the previous month", "last month"), ("over last month", "last month", "last month"),
        ("the month before last", "", "2 months ago"), ("two months ago", "", "2 months ago"), ("three months ago", "", "3 months ago"),
        ("this year", "", "this year"), ("year to date", "", "this year"), ("since January", "", "this year"), ("since the start of the year", "", "this year"),
        ("last year", "", "last year"), ("in the whole of last year", "last year", "last year"), ("two years ago", "", "2 years ago"),
        ("ever", "all time", "all time"), ("in total since I started", "all time", "all time"), ("all time", "", "all time"), ("since day one", "all time", "all time"),
        ("overall, from the very beginning", "all time", "all time"),
        ("over the last couple of months", "the last couple of months", "last 2 months"), ("the last fortnight", "", "last 2 weeks"),
    ],
    "franco": [
        ("el naharda", "", "today"), ("enaharda", "", "today"), ("embare7", "", "yesterday"), ("imbari7", "", "yesterday"), ("awel embare7", "", "2 days ago"),
        ("el esbo3 da", "", "this week"), ("el osbo3 da", "", "this week"), ("men awel el esbo3", "", "this week"),
        ("el esbo3 elly fat", "", "last week"), ("el osbo3 ely fat", "", "last week"),
        ("el shahr da", "", "this month"), ("elshahr dah", "", "this month"), ("men awel el shahr", "", "this month"), ("el shahr dah", "", "this month"),
        ("el shahr elly fat", "", "last month"), ("elshahr ely fat", "", "last month"), ("el shahr el fat", "", "last month"),
        ("el shahr elly 2abl elly fat", "", "2 months ago"),
        ("el sana di", "", "this year"), ("elsanadi", "", "this year"), ("men awel el sana", "", "this year"),
        ("el sana elly fatet", "", "last year"), ("el sana ely fatet", "", "last year"),
        ("men yom ma bada2t", "", "all time"), ("men el awel khales", "", "all time"),
        ("akher shahrein", "", "last 2 months"), ("a5er esbo3ein", "", "last 2 weeks"), ("akher yomein", "", "last 2 days"),
    ],
}
