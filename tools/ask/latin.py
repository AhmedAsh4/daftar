"""Egyptian words in the Latin letters people type them in, so that Arabic patterns can become Franco ones word by word.

A pattern is only turned when every word in it is here. more_spellings() then varies the vowels and digits, since no two people
spell Franco the same way.
"""
import re

SPELLED = dict(entry.split("=") for entry in """
كام=kam|kaam صرفت=saraft|sareft|sraft في=fe|f|fi على=3ala|3la إيه=eh|eih|eyh من=men|mn|min بكام=bekam|b_kam|bkam أكتر=aktar|akter|aktr
اللي=elly|elli|ely|illi أكبر=akbar|akbr دفعت=dafa3t|daf3t|dfa3t حاجة=7aga|haga|7agah مصاريف=masareef|masarif أنا=ana ولا=wala|wla
أغلى=aghla|a8la2|aghlaa عن=3an|3n مصاريفي=masareefy|masarifi|masareefi معايا=ma3aya|m3aya|maaya فلوسي=felosy|feloosy|floosy|flosi
وريني=wareeny|warini|wareni عايز=3ayez|3ayz|ayez بصرف=basraf|basref إجمالي=egmaly|egmali|total مني=menny|meny|mny الفلوس=el_feloos|el_floos|el_felos
أعلى=a3la|a3laa كان=kan فلوس=feloos|floos|felos رصيدي=raseedy|rasidi|raseedi كل=kol|kull و=w|we مبلغ=mablagh|mabla8 صرفي=sarfy|sarfi
الشهر=el_shahr|elshahr الصرف=el_sarf|elsarf فين=fein|feen|fen أعرف=a3raf|a3rf البنك=el_bank|elbank مجموع=magmoo3|magmo3 مصروف=masroof|masrof
دفعته=dafa3to|daf3to|dafa3toh المصاريف=el_masareef|elmasareef|el_masarif حسابي=7esaby|7sabi|hesaby بين=bein|been مرة=marra|mara جبت=gebt|gbt
رصيد=raseed|rasid دخلي=dakhly|da5ly|dakhli قولي=2oly|olly|2olly أقل=a2al|aqal|a2l تصنيف=tasneef|category إزاي=ezay|ezzay عملية=3amaleya|3amalya|transaction
قد=ad|2ad هو=howa|hwa دلوقتي=delwa2ty|dlw2ty|delwa2ti|dlwa2ty عندي=3andy|3andi|andy آخر=akher|a5er شوفلي=shofly|shoofly|shofli راحت=ra7et|rahet|ra7t
جالي=gali|gaaly|galy أنهي=anhy|anhi|enhy إمتى=emta|imta راح=ra7|rah مقارنة=mo2arna|mokarna الفرق=el_far2|elfar2|el_fark عليها=3aleiha|3leha|3aleha
فاضل=fadel|fadil|fadl فيها=feha|fiha فيه=feh|fih قبضت=2abadt|abadt|2bdt عليه=3aleih|3leh|3aleh دفعتها=dafa3taha|daf3taha اشتريت=eshtareit|eshtret|shtareit
الحساب=el_7esab|el_hesab قارن=2aren|qaren|2arn بتروح=betroo7|btroh|betro7 التصنيفات=el_tasneefat|el_categories كانت=kanet|kant حساباتي=7esabaty|7sabati
الحسابات=el_7esabat|el_hesabat حساب=7esab|hesab أشتري=ashtery|ashtri|ashtry الجاي=el_gay|elgay النهارده=el_naharda|enaharda|elnharda مين=meen|min ليه=leh|leih
صرفته=saraftoh|sarafto مع=ma3|m3a أخد=akhad|5ad|a5ad احسبلي=e7sebly|7sebly|ehsebly حولت=7awelt|hawelt|7wlt البيت=el_beit|el_bait|elbeet كده=keda|kda
المرتب=el_mortab|el_morattab|elmortab زادت=zadet|zadt أحسن=a7san|ahsan جبتها=gebtaha|gbtha حاجات=7agat|hagat الكبيرة=el_kebeera|el_kbera أشوف=ashoof|ashof
عليا=3alaya|3laya ميزانية=mizaneya|budget محتاج=me7tag|mehtag|m7tag هاتلي=hatly|hatli اتصرف=etsaraf|itsaraf اتخصم=et5asam|etkhasam|it5sm أخدت=akhadet|5adet|a5dt
شحنت=sha7nt|shahnt خصم=5asam|khasam لحد=le7ad|lehad|l7d لو=law|lw طيب=tayeb|tayyeb دخل=da5al|dakhal الدخل=el_da5l|el_dakhl|el_income قارنلي=2arenly|2arnly|qarenly
فاتورة=fatoret|fatora الرصيد=el_raseed|elrasid هصرف=hasraf|hasref جنيه=geneh|gneh|egp فكرني=fakkarny|fakrny مش=msh|mesh|mish اعرضلي=e3redly|3redly|e3rdly
يا=ya صرفنا=sarafna|srafna خرج=5arag|kharag التحويلات=el_ta7weelat|el_ta7wilat بره=barra|bara ركبت=rekebt|rkbt بقى=ba2a|b2a طب=tab|tb بعتلي=ba3atly|b3tly|ba3tly
القبض=el_2abd|el_abd نزل=nezel|nzl جاتلي=gatly|gatli بتاع=beta3|bta3 رجعلي=ragga3ly|rag3ly قلت=2allet|allet|2lt زودت=zawedt|zwdt زاد=zad|zaad
بالتصنيف=bel_tasneef|bel_category صرف=sarf|srf عمليات=3amaleyat|transactions كاش=cash انستاباي=instapay متوسط=motawaset|metwaset|average يوم=yom|youm
الميزانية=el_mizaneya|el_budget سعر=se3r|s3r ليا=leya|lya سجل=sagel|saggel أوفر=awaffar|awafr الساعة=el_sa3a|elsa3a عامل=3amel|3aml مشترياتي=moshtarayaty|moshtryati
قل=2al|2ll اشتريتها=eshtareitha|eshtretha فاضلي=fadelly|fadly|fadelli وصلت=weslet|weselt خد=5ad|khad ممكن=momken|mmkn ترى=tara ده=da|dah إحنا=e7na|ehna
خلصت=khallast|5alst أكلت=akalt|aklt طلبت=talabt|tlbt أكل=akl لبس=lebs العربية=el_3arabeya|el_3rbya لكام=le_kam|l_kam يعني=ya3ny|yani|y3ni استلمت=estalamt|stalamt
وفرت=waffart|wafart زيادة=zeyada|zyada هل=hal حسب=7asab|hasab بالتصنيفات=bel_tasneefat|bel_categories ملخص=molakhas|mola5as|summary حللي=7allely|7alely
مشوار=meshwar|mshwar المبالغ=el_mabalegh|el_mabale8 رتبلي=rattebly|ratebly|rtbly الكاش=el_cash|elcash المحفظة=el_ma7faza|el_wallet الأرصدة=el_arseda لسه=lessa|lsa
الكريدت=el_credit أدفع=adfa3 تمن=taman اليوم=el_yom|elyom المتوسط=el_motawaset|el_average روحت=ro7t|roht عملت=3amalt|3mlt العمليات=el_3amaleyat|el_transactions رمضان=ramadan
الدولار=el_dollar|eldolar اشتراك=eshterak الإيجار=el_egar|el_eegar كتير=keteer|ktir انت=enta|inta اعمل=e3mel|3mel لوحده=lewa7do|lwahdo خدت=5adt|khadt المبلغ=el_mablagh
طلعلي=talla3ly|tla3ly احسب=e7seb|ehseb النت=el_net|elnet مرتبي=mortaby|morattaby|mrtbi حولي=7awelly|7wly لأ=la2|la تصنيفات=tasneefat|categories دفعة=daf3a طلب=talab|order
أحوش=a7awesh صارف=saref|sarif اتدفع=etdafa3|itdfa3 دفعنا=dafa3na|dfa3na طلع=tele3|tl3 ضيعت=dayya3t|day3t كلفتني=kalefetny|kalftny|kallefetny كلفني=kalefny|kallefny
تكلفة=taklefet|taklefa اديت=edeit|adet|2edet بعته=ba3atoh|ba3ato طلبات=talabat بنزين=banzeen|benzin كهربا=kahraba|khrba حجزت=7agazt|hagazt رسوم=rosoom|fees كورسات=courses
القهوة=el_2ahwa|el_ahwa بقت=ba2et|b2t اداني=edany|2edany|adani اتحولي=et7awelly|et7wly وصلني=wasalny|weselny كسبت=kesebt|ksbt الإيداعات=el_eda3at|el_deposits
شهر=shahr قصاد=osad|2osad إني=enny|inni نسبة=nesbet|nesba بتاخد=beta5od|btakhod مكلفاني=mekallefany|mkalfany قسم=2assem|2sm توزيع=tawzee3|tawzi3 ترتيب=tarteeb|trtib
تفاصيل=tafaseel|tafasil النوع=el_no3 مبالغ=mabalegh|mabale8 أكلة=akla الدفعات=el_daf3at تحويل=ta7weel|ta7wil واحدة=wa7da|wahda ينفع=yenfa3|ynf3 أقدر=a2dar|adar
السنة=el_sana عدد=3adad|3dd أصغر=asghar|as8ar الدهب=el_dahab|eldhb فواتير=fawateer|fwater القسط=el_2est|el_est ضيف=deef|dif حول=7awel|hawel امسح=emsa7|emsah رقم=raqam|rakam
أرخص=arkhas|ar5s الجو=el_gaw|elgw شكرا=shokran|thx بنك=bank كسب=keseb أغير=a8ayar|aghayar أعمل=a3mel|a3ml شغال=sha8al|shaghal صرفتها=saraftaha|sarftha بدفع=badfa3|bdfa3
وصل=wesel|wsl مكلفني=mekallefny|mkalfny خصومات=5osomat|khosomat مدفوعات=madfo3at حولته=7aweltoh|7awelto الإجمالي=el_egmaly|el_total جيبلي=geebly|gibly اديني=edeeny|edini
عرفني=3arrafny|3rfny عارف=3aref|3arf هي=heya|hya ومصاريف=w_masareef بالظبط=bezabt|belzabt سددت=saddedt|sadedt حاسبت=7asebt هدية=hedeya|gift حد=7ad|had قللت=2allelt|2llt
وكام=w_kam أقارن=a2aren|aqaren أسوأ=aswa2|aswa ماشي=mashy|mashi بتضيع=betdee3|btdi3 الأعلى=el_a3la الحاجات=el_7agat|el_hagat قسملي=2assemly|2semly تحليل=ta7leel|analysis
تقسيم=ta2seem|taqseem لخصلي=lakhasly|la5asly تقرير=ta2reer|report خرجت=5araget|kharget المشتريات=el_moshtarayat|el_purchases الحالي=el_7aly|el_haly أجيب=ageeb|agib
عشان=3ashan|3shan بكرة=bokra|bukra هيبقى=hayeb2a|hayb2a بعد=ba3d قبل=2abl|abl اعملي=e3mely|3mely دولار=dollar|dolar معاد=ma3ad رجع=ragga3|rag3
عاوز=3awez|3awz قوليلي=2olely|2olely اجمعلي=egma3ly|gma3ly تقولي=te2oly|t2oly بندفع=bendfa3|bndf3 اتسحب=etsa7ab|itshb بعت=ba3at|b3t عملتها=3amaltaha شربت=sherebt|shrbt قهوة=2ahwa|ahwa
هدوم=hodoom|hdoom خضار=khodar|5odar مواصلات=mowaslat|mwaslat حطيت=7atteit|7atet فولت=fawwelt|fwlt الموبايل=el_mobile إيجار=egar|eegar مياه=mayya|maya دوا=dawa|dwa
سينما=cinema سافرت=safert|safrt طيران=tayaran اتبرعت=etbarra3t|tbar3t طلعت=talla3t|tl3t صدقة=sada2a|sadaka هدايا=hadaya بقالة=ba2ala|bqala دافع=dafe3|daf3 دفتر=daftar
سمحت=sama7t|smht بص=boss حولتلي=7awletly|7wltly غليت=ghelyet|8elyet غلي=gheli|8ely وضعي=wad3y|wad3i حاسس=7ases|hases صح=sa7|sah التصنيف=el_tasneef|el_category
مقسمة=me2assema|m2sma مخلص=mekhallas|m5ls متوزع=metwaze3|mtwza3 عليهم=3aleihom|3lehom عملته=3amaltoh|3amalto الأغلى=el_aghla|el_a8la كله=kollo|kolo عمل=3amal اتكلف=etkallef
مدفوعاتي=madfo3aty مشاويري=mashaweery|mashawiri طلباتي=talabaty|tlbati المدفوعات=el_madfo3at المجموع=el_magmoo3|el_magmo3 الكلي=el_kolly اديته=edeitoh|edeto بصلي=bosely
جمعلي=gamma3ly|gm3ly عايزة=3ayza|ayza نفسي=nefsy|nfsi فاكر=faker|fakr ناسي=nasy|nasi تقريبا=ta2reeban|taqriban بنصرف=bensraf|bnsrf اتحول=et7awel مشي=meshy|mshy فراخ=ferakh|fera5
ولحمة=w_la7ma فاكهة=fakha جزمة=gazma أدوية=adweya|adwya كتب=kotob أثاث=asas|afsh اتغديت=etghadeit|et8adet اتعشينا=et3ashena|t3shena فطرت=feteert|fetrt طلبنا=talabna|tlbna دليفري=delivery
تاكسيات=taxiyat|taxis ركنت=rakant|rknt ركنة=rakna|parking باقة=ba2a_net|bakaa جددت=gaddedt|gdedt غاز=ghaz|gaz للدكتور=lel_doctor|ll_dr تحاليل=ta7aleel|ta7alil صلحت=salla7t|sla7t
المدرسة=el_madrasa اتفسحنا=etfasa7na لعبت=le3ebt|l3bt بولينج=bowling فندق=fondo2|hotel زكاة=zakah|zakat عمولات=3omolat عمولة=3omola|3mola الشغل=el_shoghl|el_sho8l
بعتتلي=ba3atetly|b3ttly ادتني=edetny|adtni رجعتلي=ragga3etly|rg3tly لحسابي=le_7esaby|l7sabi بقبض=ba2bad|babd زي=zay|zy ارتفعت=ertafa3et وصرف=w_sarf ضد=ded|vs مقابل=mo2abel|vs
متوزعة=metwaza3a|mtwz3a ضاعت=da3et|d3t بضيع=badayya3|bday3 واكلة=wakla|wakla زود=zawed|zwd رفعت=rafa3et وزع=wazza3|wz3 نوع=no3 بند=band بالتفصيل=bel_tafseel|bltafsil
أفهم=afham شراء=shera|shera2 تحويلات=ta7weelat|ta7wilat مشتريات=moshtarayat|purchases تمنها=tamanha غالية=ghalya|8alya الأكبر=el_akbar رتب=ratteb|rtb كلها=kolaha|kolha
هدفع=hadfa3 يوميا=yawmeyan|yomian بروح=baroo7|broh الليل=el_leil|ellel الصبح=el_sob7|elsobh الفواتير=el_fawateer|el_bills قسط=2est|est كنت=kont
عاملة=3amla الكبير=el_kebeer|el_kbir للصغير=lel_soghayar|ll_so8ayr النهاردة=enaharda امبارح=embare7|embareh وعلى=w_3ala وفي=w_fe وصرفت=w_saraft ودفعت=w_dafa3t بيتصرف=byetsaraf
إزيك=ezayak تمام=tamam أهلا=ahlan هاي=hi بحبك=ba7ebak ههههه=hahaha فاهم=fahem أصرف=asraf هخلص=hakhallas الأهلي=el_ahly الأسبوع=el_esbo3
""".split())


def turned(text):
    """An Arabic pattern in Latin letters, as a list of choices for each word, or None when a word isn't known."""
    choices = []
    for word in text.split():
        end = "?" if word.endswith("؟") else ""
        word = word.rstrip("؟،")
        slot = re.fullmatch(r"([بل])?(\{\w+\??\})", word)
        if not word:
            choices.append([end])
        elif slot:
            choices.append([{"ل": "le ", "ب": "be "}.get(slot[1], "") + slot[2] + end])
        elif word in SPELLED:
            choices.append([said.replace("_", " ") + end for said in SPELLED[word].split("|")])
        else:
            return None
    return choices


_SWAPS = [("ee", "i"), ("oo", "o"), ("oo", "ou"), ("ei", "e"), ("kh", "5"), ("5", "kh"), ("gh", "8"), ("7", "h"), ("sh", "4"), ("3a", "a"),
          ("2a", "a"), ("ou", "o"), ("aa", "a"), ("ll", "l"), ("ss", "s"), ("tt", "t"), ("y", "i"), ("q", "2"), ("ein", "en")]


def more_spellings(pick, word):
    """One more way to spell a Franco word."""
    if len(word) < 3 or not re.search("[a-z]", word) or word.isdigit():
        return word
    if pick.random() < .4:  # a vowel inside left out, as in m3aya
        spots = [m.start() for m in re.finditer(r"(?<=\w)[aeiou](?=\w)", word)]
        if spots and len(word) > 4:
            at = pick.choice(spots)
            return word[:at] + word[at + 1:]
    known = [(a, b) for a, b in _SWAPS if a in word]
    if known:
        a, b = pick.choice(known)
        return word.replace(a, b, 1)
    return word
