import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/**
 * Original 2x pixel charts for WayfarerModel. No source images or game assets.
 * Run from the project root with java tools/atelier/WayfarerWeave.java.
 * All placements below use texels. The model uses half those coordinates.
 */
public final class WayfarerWeave {
    private static final Path DIR=Path.of("src/main/resources/assets/crownatlas/textures/entity/wayfarer");
    private record Dyes(String id,int skin,int hair,int eyes,int linen,int coat,int trim,int hat,int beard){}
    private static final Dyes[] JOBS={
        new Dyes("netter",0xc98661,0x603828,0x446257,0xc4ac80,0x48766e,0xc97942,0x356264,1),
        new Dyes("porter",0xac6849,0x39251e,0x77512d,0xb9966c,0x8d5134,0xd1a761,0x673629,2),
        new Dyes("traveller",0xd39a72,0x7d462c,0x536e72,0xc8b699,0x52613d,0xbc843c,0x46563b,3),
        new Dyes("pilot",0xc68a63,0x9a876c,0x354f64,0xd8c6a3,0x2d4b60,0xc59246,0x34465a,2),
        new Dyes("hand",0xc28b5f,0x4e3021,0x365b5a,0xcbbb91,0x486e81,0xe0cb99,0x925339,0),
        new Dyes("watch",0xe0ac85,0x56301c,0x5b6332,0xbaad8e,0x34485e,0x9d4429,0x57606c,3),
        new Dyes("raider",0xb87d57,0x392622,0x573e31,0xad9c77,0x573f39,0xb35239,0x803327,1),
        new Dyes("mate",0xb67950,0x55413a,0x547c72,0xd5c29e,0x642e34,0xd3a44e,0x7b343e,2),
        new Dyes("foreman",0xba7456,0x522b22,0x6c4330,0xd2b989,0x315357,0xe1a947,0x9f482c,0),
        new Dyes("courier",0xc89979,0x462b1e,0x385e70,0xd3c194,0x86372e,0xd7a853,0x532b24,1),
        new Dyes("herb",0xd59f76,0x7a3427,0x565d2c,0xc6aa81,0x516342,0xc09251,0x3b4721,0)
    };
    // Rows follow the name order in the traveller catalogue. These are
    // portraits, so a road actor cannot change face after an unload.
    private enum Brow { LEVEL, HIGH, DOWN, LOW, ARCH, GREY }
    private record Person(Dyes dyes,Brow brow,String fringe,int eyeDepth,boolean aged){}
    private static final Person[] PEOPLE={
        new Person(new Dyes("courier",0xb87151,0x633526,0x473427,0xb69e7e,0x395873,0xb49660,0x29435c,2),Brow.LEVEL,"6433333222233357",1,true),
        new Person(new Dyes("courier",0xe0a87b,0xb87e3e,0x3c4e59,0xd6bd90,0xa86f2b,0xd9bd78,0x865421,0),Brow.HIGH,"8665554332233357",2,false),
        new Person(new Dyes("courier",0xcda78c,0xada08b,0x57534d,0xc6ae8b,0x5d4335,0x966848,0x6a5140,4),Brow.DOWN,"9754333223334579",1,true),
        new Person(new Dyes("courier",0x945535,0x241b19,0x342520,0xb89e77,0x86362e,0xbf804a,0x723021,0),Brow.LOW,"7554543445434358",2,false),
        new Person(new Dyes("herb",0xbf8969,0xc9bca1,0x534038,0xe1cfa6,0x546039,0x937541,0x48532d,0),Brow.GREY,"8744432112345578",1,true),
        new Person(new Dyes("herb",0xedb38c,0x934229,0x4b5331,0xeee1c5,0xcdbc97,0x607350,0x5a673b,0),Brow.ARCH,"8554332223345568",2,false),
        new Person(new Dyes("herb",0xd48e68,0x77624f,0x392b20,0xcbb798,0x66422f,0xb07a41,0x644c32,2),Brow.DOWN,"9610000000000169",1,true),
        new Person(new Dyes("herb",0xaf7954,0x2c211d,0x43332c,0xbaac85,0x35586a,0xbc915a,0x345665,3),Brow.LEVEL,"7555444454444557",2,false),
        new Person(new Dyes("foreman",0xa66648,0x8d8173,0x4d3429,0xd4bc92,0x883d35,0xbc8251,0x6b3930,0),Brow.LEVEL,"7432221111222347",1,true),
        new Person(new Dyes("foreman",0xe5ab84,0xbd924e,0x404f5c,0xead5a5,0xb17b33,0x7e432e,0xc79c58,0),Brow.HIGH,"8554433222345558",2,false),
        new Person(new Dyes("foreman",0xd8ad96,0x302526,0x514036,0xe4c9ad,0x314d69,0xa67c4d,0x26394c,0),Brow.ARCH,"8654322112234568",1,true),
        new Person(new Dyes("foreman",0x854b34,0x22191a,0x382721,0xbfa681,0x53613c,0xc18746,0x8d482c,0),Brow.LOW,"8654543454344558",2,false),
        new Person(new Dyes("foreman",0xbd8258,0xd8c8a7,0x443327,0xe0caab,0xc7b390,0x943329,0x95362e,0),Brow.GREY,"8654333222334568",1,true),
        new Person(new Dyes("netter",0xc99476,0x8a6448,0x56463a,0xcbbf9d,0x384d65,0xd0be8e,0x6a3740,0),Brow.DOWN,"7543321222334557",1,true),
        new Person(new Dyes("netter",0xcf936d,0x84644b,0x584138,0xbfa784,0x506246,0xae6e31,0x774835,2),Brow.HIGH,"7554122233334567",2,true),
        new Person(new Dyes("netter",0xba714f,0x432524,0x4a392b,0xf1d3a4,0x3b716d,0xd59d50,0xb9884d,0),Brow.ARCH,"8654434321222357",2,false),
        new Person(new Dyes("netter",0xa6654b,0x412421,0x634029,0xc29365,0x68352f,0xae7741,0x354f66,3),Brow.LOW,"8455453433424457",2,false),
        new Person(new Dyes("netter",0xab7051,0xd2bf98,0x58402c,0xc7b796,0x6b5031,0xbf9d3e,0x405d41,4),Brow.GREY,"8632221112223557",1,true),
        new Person(new Dyes("porter",0xce8c6a,0x51332a,0x40535b,0xcab798,0x82432d,0xb79068,0x76422d,3),Brow.HIGH,"7543343323454447",2,false),
        new Person(new Dyes("porter",0xe3b084,0xa86b3a,0x66472c,0xd8c9a8,0x335365,0xb48546,0x284558,0),Brow.ARCH,"8665534322233457",2,false),
        new Person(new Dyes("porter",0xa96646,0x3c2821,0x4a3428,0xdec292,0x995033,0xe3b962,0x3b5e51,2),Brow.LEVEL,"7544343323323347",1,false),
        new Person(new Dyes("porter",0xb87558,0x9c8468,0x664530,0xc9aa87,0x5d6252,0x9f5638,0x74342b,4),Brow.DOWN,"7422333443233347",1,true),
        new Person(new Dyes("porter",0x8c513a,0x34231e,0x3c2a22,0xc5ab7a,0x445349,0xbb7837,0x9e712f,2),Brow.LOW,"7653432543434357",2,false),
        // The first cart road. Keep all earlier portrait/file indices stable.
        new Person(new Dyes("courier",0xcf9167,0x3d291e,0x456248,0xd9c697,0x2e5849,0xb55c36,0x75482d,3),Brow.HIGH,"7653222333455567",1,false),
        new Person(new Dyes("traveller",0xe8ab87,0x58281f,0x4b5266,0xe2c58b,0x7c3444,0xc68d49,0x753e47,0),Brow.ARCH,"8654332234566557",2,false),
        new Person(new Dyes("herb",0xc58a63,0xa86933,0x44584b,0xdfc492,0x9b6124,0x3c5441,0x534f30,2),Brow.LEVEL,"6534455554332458",1,false),
        new Person(new Dyes("porter",0xb37b5c,0x312522,0x544232,0xc4b08b,0x584561,0xc08e54,0x4c3643,4),Brow.DOWN,"7443332112345579",2,true),
        new Person(new Dyes("herb",0xc98a69,0x653721,0x3c4948,0xeacda4,0x315b69,0xbb834f,0xe0cfaa,0),Brow.HIGH,"8655443322333458",1,true)
    };
    // Redridge. Skin, hair, iris, linen, wool, edging, hat and beard.
    private static final Person[] RIDGE={
        new Person(new Dyes("redwork",0xb6784f,0x50301e,0x53412c,0xe4cf9c,0xb79b6c,0x943d2b,0x964535,3),Brow.HIGH,"6543332233433457",1,false),
        new Person(new Dyes("redwork",0xbd8061,0x433c37,0x554535,0xcdb089,0x3d3a38,0x70452f,0x6a4332,2),Brow.DOWN,"3200000000000024",1,true),
        new Person(new Dyes("redwork",0xe3ae85,0x884225,0x526640,0xdbc795,0x5f6b43,0x884431,0x834930,0),Brow.ARCH,"9655433223344568",2,false),
        new Person(new Dyes("redwork",0xbb8464,0x493626,0x565440,0xe2d2b2,0x943727,0xb99454,0x74797d,4),Brow.LEVEL,"7643433223333368",1,false),
        new Person(new Dyes("redwork",0xc78961,0x2c2528,0x65472e,0xd2c29f,0x405568,0xaf6d32,0xa46031,0),Brow.ARCH,"9653333223334569",2,true),
        new Person(new Dyes("redwork",0xd1a482,0x796b5d,0x50565b,0xdfcfa8,0x51445a,0x924936,0x43374a,0),Brow.GREY,"8544332112344567",1,true)
    };
    // Visitors on the south street. Same cloth traders, different professions.
    private static final Person[] SOUTH={
        new Person(new Dyes("southwalk",0xdb9970,0xb98b4e,0x486378,0xd8c8a4,0x465f73,0x92392e,0x304457,0),Brow.HIGH,"6423445432324457",1,false),
        new Person(new Dyes("southwalk",0xc07f59,0x4a2f24,0x50653e,0xe3cf91,0x7f9170,0xa63d32,0xc19954,0),Brow.ARCH,"8644333342323467",2,false),
        new Person(new Dyes("southwalk",0xb9875f,0x29231f,0x583922,0xd8c8a4,0x2f6664,0xbe8d35,0x5c3832,1),Brow.LOW,"7534333334444557",1,true),
        new Person(new Dyes("southwalk",0xe4ae90,0x7a4a32,0x684331,0xdec899,0x70465c,0x77736d,0x57717e,0),Brow.LEVEL,"8654332211223457",2,false),
        new Person(new Dyes("southwalk",0xb97049,0x33261f,0x4a3e36,0xd8c8a4,0xa8643f,0x59605f,0x6b4630,3),Brow.DOWN,"4322222222322234",1,true)
    };
    // The salt pans and the tally booth share a narrow sea-blue selvedge.
    private static final Person[] COAST={
        new Person(new Dyes("salter",0x9a5b3c,0x3b261c,0x594626,0xd8c7a5,0xb59566,0x3f8f98,0xd9b66e,3),
                Brow.DOWN,"5422222233223457",1,true),
        new Person(new Dyes("factor",0xeac1a3,0xb98f61,0x486473,0xeee5d5,0x718894,0x3f8f98,0x536873,0),
                Brow.ARCH,"8744321223344568",2,false)
    };
    private static final Person SAILMAKER=new Person(
            new Dyes("sailmaker",0xbe8966,0x76655b,0x495f66,0xbfa981,0x2c4154,0x516777,0x564f4c,2),
            Brow.GREY,"7543333443433457",1,true);
    private static final Person CHANDLER=new Person(
            new Dyes("chandler",0xc98a65,0x47322b,0x524b39,0xc8b58f,0x75606a,0x4b4140,0xb99655,0),
            Brow.LEVEL,"7433332332233467",2,false);
    private static final Person[] WATCHERS={
        new Person(new Dyes("pierlamp",0xbe8b68,0xb8b09d,0x47666b,0xb4ad94,0x2f4a3c,0x9fbfc2,0x49372f,2),Brow.GREY,"9643335643234568",1,true),
        new Person(new Dyes("pierlamp",0xb97656,0x342423,0x70472d,0xc4b493,0x6a403a,0x8e3b3a,0x943f3a,0),Brow.LEVEL,"7633222344334589",2,false),
        new Person(new Dyes("pierlamp",0xb76c47,0x6f4329,0x496250,0xd8d2c0,0x975a35,0xc3995d,0xb68a4c,4),Brow.LOW,"8554422333224677",1,true),
        new Person(new Dyes("pierlamp",0xe0a378,0x954926,0x427470,0xe3c798,0x2e5f7a,0xc99545,0x30536b,0),Brow.ARCH,"8665432223445579",2,false),
        new Person(new Dyes("pierlamp",0xd29769,0x49322a,0x5b452f,0xb09261,0x583131,0xb9812f,0x4c3026,1),Brow.HIGH,"8643332332233458",1,false)
    };
    // Named stall keepers, portrait order follows CounterFolk.Member.number.
    // Uniform dyes follow the home market; the overgarment follows the job.
    private static final Person[] STALLS={
        // 2/0 FLETCHER
        new Person(new Dyes("stall",0xe1a37a,0x432722,0x4f3a2e,0xbcb99f,0x486658,0xbc9652,0x593829,0),Brow.LOW,"8554444554323457",1,false),
        // 2/1 TOOLS
        new Person(new Dyes("stall",0xd39a6f,0x2e2422,0x5e6b76,0xe1c79b,0x526076,0xb9996c,0x683b31,2),Brow.ARCH,"7532333332333447",1,false),
        // 2/2 BALANCE
        new Person(new Dyes("stall",0xe1a37a,0xb3aa96,0x574933,0xd2ba89,0x84372e,0xbb9648,0x48402f,0),Brow.HIGH,"8654533223434458",2,true),
        // 19/0 BALANCE
        new Person(new Dyes("stall",0xc27f5a,0x432722,0x37494d,0xc5a27b,0xac8e49,0x6b6a45,0x927558,3),Brow.HIGH,"8444533222334568",1,false),
        // 19/1 SALT
        new Person(new Dyes("stall",0xc38462,0x2e2422,0x4d4a39,0xb4a47d,0xb2944f,0x71704b,0x634f36,0),Brow.DOWN,"6332223322233357",2,false),
        // 37/0 SCRIBE
        new Person(new Dyes("stall",0xc27f5a,0xa69783,0x64472e,0xd2ba89,0x9d4f29,0x584430,0x7a4a36,2),Brow.GREY,"8554444554323457",2,true),
        // 37/1 DYER
        new Person(new Dyes("stall",0xc38462,0x604231,0x476368,0xc9b896,0xa3552f,0x5e4a36,0x7f4f3b,0),Brow.ARCH,"7532333332333447",1,false),
        // 37/2 LOOM
        new Person(new Dyes("stall",0xc27f5a,0x6a5b4c,0x37494d,0xc5a27b,0x435e65,0x8a785a,0x443733,3),Brow.HIGH,"8654533223434458",1,false),
        // 39/0 TOOLS
        new Person(new Dyes("stall",0xe1aa86,0x7f5435,0x574933,0xd4c29e,0xc9ab66,0x65643f,0x634f36,0),Brow.HIGH,"7532333332333447",1,false),
        // 39/1 PRODUCE
        new Person(new Dyes("stall",0x8b5036,0x984625,0x4f593e,0xbcb99f,0xbd9f5a,0x6b6a45,0xae8750,0),Brow.DOWN,"8654533223434458",1,false),
        // 39/2 GRAIN
        new Person(new Dyes("stall",0xe1aa86,0x8d673c,0x635234,0xe1c79b,0xc3a560,0x71704b,0x9C7538,0),Brow.LEVEL,"8754322233332458",2,false),
        // 40/0 ICE
        new Person(new Dyes("stall",0xcd8d6a,0x91877b,0x755034,0xc9b896,0x627986,0xd2ccbc,0xb58955,2),Brow.GREY,"7522343333343327",2,true),
        // 40/1 FISH
        new Person(new Dyes("stall",0xbf8963,0x7f5435,0x64472e,0xc5a27b,0x687f8c,0xd8d2c2,0x3d3540,0),Brow.DOWN,"8654332212233468",1,false),
        // 50/0 AMBER
        new Person(new Dyes("stall",0xbf8963,0x7f5435,0x37494d,0xe1c79b,0xb89a55,0x71704b,0x68543b,0),Brow.LEVEL,"7532333332333447",2,false),
        // 53/0 HERBS
        new Person(new Dyes("stall",0x8b5036,0x8d673c,0x5e6b76,0xbcb99f,0x506251,0x856d4f,0x9C7538,2),Brow.ARCH,"6332223322233357",1,false),
        // 76/0 BALANCE
        new Person(new Dyes("stall",0xcd8d6a,0x91877b,0x64472e,0xd4c29e,0x474a4e,0x8c5a3c,0xb58955,2),Brow.GREY,"7532333332333447",1,true),
        // 76/1 ORE
        new Person(new Dyes("stall",0xbf8963,0x925934,0x476368,0xbcb99f,0x4d5054,0x926042,0x404751,0),Brow.LEVEL,"8654533223434458",2,false),
        // 76/2 TOOLS
        new Person(new Dyes("stall",0xcd8d6a,0x69412c,0x37494d,0xe1c79b,0x53565a,0x865436,0x454c56,1),Brow.LOW,"8754322233332458",1,false),
        // 77/0 ORE
        new Person(new Dyes("stall",0xe5ae80,0x984625,0x574933,0xc9b896,0x5e6165,0x8c5a3c,0x4a515b,0),Brow.DOWN,"7522343333343327",1,false),
        // 77/1 BALANCE
        new Person(new Dyes("stall",0xcc9369,0x8d673c,0x4f593e,0xc5a27b,0x64676b,0x926042,0x57423d,0),Brow.LEVEL,"8654332212233468",1,false),
        // 86/0 BOOKS
        new Person(new Dyes("stall",0xe1a37a,0x604231,0x4f3a2e,0xe1c79b,0x506251,0x856d4f,0x394538,0),Brow.DOWN,"7433443222343347",1,false),
        // 86/1 CANDLES
        new Person(new Dyes("stall",0xd39a6f,0xa69783,0x5e6b76,0xd2ba89,0x445645,0x8b7355,0x3e4a3d,2),Brow.GREY,"7522343333343327",2,true),
        // 86/2 HERBS
        new Person(new Dyes("stall",0xe1a37a,0x5c3020,0x574933,0xc9b896,0x4a5c4b,0x91795b,0x9C7538,0),Brow.LOW,"8654332212233468",1,false),
        // 94/0 TIMBER
        new Person(new Dyes("stall",0xe1aa86,0x925934,0x37494d,0xb4a47d,0x627986,0xd2ccbc,0x46473e,3),Brow.HIGH,"8754322233332458",2,false),
        // 94/1 FISH
        new Person(new Dyes("stall",0x8b5036,0x69412c,0x4d4a39,0xd4c29e,0x687f8c,0xd8d2c2,0x3d3540,0),Brow.DOWN,"8444533222334568",1,false),
        // 94/2 FELT
        new Person(new Dyes("stall",0xe1aa86,0xa69783,0x755034,0xbcb99f,0x5c7380,0xded8c8,0x423a45,2),Brow.GREY,"6332223322233357",1,true),
        // 104/0 HONEY
        new Person(new Dyes("stall",0x985637,0xc28c50,0x635234,0xd2ba89,0x506251,0x856d4f,0x9C7538,0),Brow.LOW,"7433443222343347",1,false),
        // 104/1 CANDLES
        new Person(new Dyes("stall",0x935337,0x604231,0x4f3a2e,0xc9b896,0x445645,0x8b7355,0xb58955,2),Brow.ARCH,"7522343333343327",2,false),
        // 105/0 SALT
        new Person(new Dyes("stall",0xbf8963,0x925934,0x574933,0xbcb99f,0x547478,0xbeb392,0x3c4957,0),Brow.LEVEL,"8754322233332458",1,false),
        // 105/1 ICE
        new Person(new Dyes("stall",0xcd8d6a,0x69412c,0x4f593e,0xe1c79b,0x5a7a7e,0xb2a786,0x414e5c,0),Brow.LOW,"8444533222334568",2,false),
        // 105/2 FISH
        new Person(new Dyes("stall",0xbf8963,0xb3aa96,0x635234,0xd2ba89,0x608084,0xb8ad8c,0x465361,0),Brow.ARCH,"6332223322233357",1,true),
        // 107/0 LOOM
        new Person(new Dyes("stall",0xaf6e4b,0x2e2422,0x755034,0xc5a27b,0x4f6f73,0xbeb392,0x8a6243,2),Brow.ARCH,"8444533222334568",2,false),
        // 107/1 DYER
        new Person(new Dyes("stall",0xa46948,0x382729,0x64472e,0xb4a47d,0x436367,0xb2a786,0x3c4957,0),Brow.HIGH,"6332223322233357",1,false),
        // 115/0 GRAIN
        new Person(new Dyes("stall",0xd39a6f,0xa69783,0x37494d,0xd2ba89,0xac8e49,0x6b6a45,0xae8750,2),Brow.GREY,"8654332212233468",1,true),
        // 129/0 SCRIBE
        new Person(new Dyes("stall",0xe1aa86,0x69412c,0x5e6b76,0xe1c79b,0x445645,0x91795b,0x434f42,0),Brow.DOWN,"7522343333343327",1,false),
        // 129/1 BOOKS
        new Person(new Dyes("stall",0x8b5036,0xc28c50,0x574933,0xd2ba89,0x4a5c4b,0x856d4f,0x59423b,0),Brow.LEVEL,"8654332212233468",2,false),
        // 130/0 FLETCHER
        new Person(new Dyes("stall",0x985637,0x8d673c,0x635234,0xd4c29e,0x5e6165,0x8c5a3c,0x404751,0),Brow.HIGH,"8444533222334568",1,false),
        // 135/0 FELT
        new Person(new Dyes("stall",0xd39a6f,0x3d2923,0x4d4a39,0xb4a47d,0xc2a070,0x80513c,0x8c5443,0),Brow.DOWN,"8654332233344558",1,false),
        // 139/0 HONEY
        new Person(new Dyes("stall",0xcd8d6a,0x6a5b4c,0x574933,0xc5a27b,0x506251,0x856d4f,0x9C7538,0),Brow.HIGH,"8754322233332458",2,false),
        // 142/0 SCRIBE
        new Person(new Dyes("stall",0xe1aa86,0x3d2923,0x476368,0xc9b896,0x233e54,0xc4b595,0xb58955,0),Brow.LEVEL,"4311111100002235",1,false),
        // 142/1 BALANCE
        new Person(new Dyes("stall",0x8b5036,0x796a5e,0x37494d,0xc5a27b,0x29445a,0xcabb9b,0x436c6a,0),Brow.LOW,"7433443222343347",2,true),
        // 144/0 BOOKS
        new Person(new Dyes("stall",0xe1aa86,0x925934,0x755034,0xe1c79b,0xbc9a6a,0x744530,0x8c5443,1),Brow.LOW,"4311111100002235",1,false),
        // 144/1 NAVIGATOR
        new Person(new Dyes("stall",0x8b5036,0x69412c,0x64472e,0xd2ba89,0xc2a070,0x7a4b36,0x915948,0),Brow.ARCH,"7433443222343347",1,false),
        // 153/0 FLAGS
        new Person(new Dyes("stall",0x935337,0x5c3020,0x37494d,0xd4c29e,0x2f4a60,0xcabb9b,0x57423d,1),Brow.LOW,"8654332233344558",1,false),
        // 163/0 NAVIGATOR
        new Person(new Dyes("stall",0x8b5036,0x796a5e,0x5e6b76,0xb4a47d,0x405b71,0xbeaf8f,0x436c6a,4),Brow.ARCH,"7522343333343327",2,true),
        // 163/1 LOOM
        new Person(new Dyes("stall",0xe1aa86,0x3d2923,0x574933,0xd4c29e,0x344f65,0xc4b595,0x48716f,3),Brow.HIGH,"8654332212233468",1,false),
        // 163/2 FLAGS
        new Person(new Dyes("stall",0x8b5036,0xb3aa96,0x4f593e,0xbcb99f,0x3a556b,0xcabb9b,0x4d7674,0),Brow.DOWN,"7654321234554446",1,true),
        // 164/0 AMBER
        new Person(new Dyes("stall",0xbf8963,0x91877b,0x4d4a39,0xd2ba89,0xbc9a6a,0x744530,0xb58955,2),Brow.GREY,"6332223322233357",1,true),
        // 164/1 FELT
        new Person(new Dyes("stall",0xcd8d6a,0x5c3020,0x755034,0xc9b896,0xc2a070,0x7a4b36,0x874f3e,0),Brow.HIGH,"8654332233344558",2,false),
        // 164/2 SPICES
        new Person(new Dyes("stall",0xbf8963,0x3d2923,0x64472e,0xc5a27b,0xb69464,0x80513c,0x8c5443,0),Brow.DOWN,"4311111100002235",1,false)
    };
    private static final int[][] APRONS={
        {0x6b4627,0xb28b56},
        {0x4b3426,0xb48651},
        {0x503638,0xc49855},
        {0x715143,0xb59453},
        {0x59392b,0xb99857},
        {0x3c302f,0xb68c56},
        {0x6E3948,0xc57b4c},
        {0x4e6156,0xb96f40},
        {0x5f483d,0xa88a64},
        {0x66552e,0xa66736},
        {0x6c5b34,0xaa6b3a},
        {0x385357,0x97754f},
        {0x3e595d,0x9b7953},
        {0x715143,0xbd9c5b},
        {0x66552e,0xaa6b3a},
        {0x5f3f31,0xb59453},
        {0x533c31,0xa88a64},
        {0x594237,0xac8e68},
        {0x5f483d,0xb0926c},
        {0x59392b,0xb59453},
        {0x3c302f,0xb28852},
        {0x5b4334,0xb78945},
        {0x786740,0xaa6b3a},
        {0x5f483d,0xa48660},
        {0x2c474b,0x9b7953},
        {0x695648,0xc17748},
        {0x72613a,0xaa6b3a},
        {0x61493a,0xaf813d},
        {0x715143,0xb99857},
        {0x2c474b,0x9f7d57},
        {0x324d51,0xa3815b},
        {0x4e6156,0xb96f40},
        {0x6E3948,0xbd7344},
        {0x7e6d46,0xa66736},
        {0x362a29,0xba905a},
        {0x3c302f,0xae844e},
        {0x5b4334,0xb38541},
        {0x695648,0xc17748},
        {0x7e6d46,0xaa6b3a},
        {0x362a29,0xae844e},
        {0x5f3f31,0xb99857},
        {0x423635,0xb68c56},
        {0x483c3b,0xba905a},
        {0x424f6b,0xb96f40},
        {0x362a29,0xb28852},
        {0x4e6156,0xc17748},
        {0x424f6b,0xc57b4c},
        {0x6b4b3d,0xb59453},
        {0x695648,0xbd7344},
        {0x59392b,0xbd9c5b}
    };

    private void shopWear(int index){
        var p=STALLS[index];
        var d=p.dyes;
        int leather=APRONS[index][0],fringe=APRONS[index][1];
        int mode=(index+1)%6;
        // Dyed wool hose and soft cuffs, separate from the boot UV.
        int hose=switch(index%5){
            case 0 -> 0x494034;
            case 1 -> 0x383a3f;
            case 2 -> 0x504135;
            case 3 -> 0x474839;
            default -> 0x51443b;
        };
        weave(0,32,32,32,hose);
        stripe(0,51+mode%3,32,shift(hose,10));
        for(int x=4;x<28;x+=8)bar(x,44,1,8,shift(hose,-12));
        int boot=shift(leather,(index%4)*4-23);
        weave(208,224,32,16,boot);
        stripe(208,232,32,shift(boot,24));
        for(int y=234;y<=237;y+=2)stitch(217,y,6,shift(boot,26));
        bar(208,238,32,2,0x31281f);
        // Two early smiths wear ash-grey linen rolled to the elbow.
        if(index==1||index==8||index==17){
            weave(80,46,32,4,shift(d.linen,-12));
            weave(80,50,32,8,d.skin);
            stripe(80,49,32,shift(d.linen,-40));
            for(int x:new int[]{83,89,93,99,103,107})put(x,52+x%5,shift(d.skin,-37));
        }
        if(index%4==2||index%5==3){
            weave(80,47,32,7,shift(d.coat,-10));
            stripe(80,53,32,d.trim);
        }
        // Two shaded fabric tiles sampled by the articulated outfit.
        weave(0,144,84,40,leather);
        weave(84,184,84,40,fringe);
        weave(168,104,84,40,shift(leather,-6));
        for(int x:new int[]{1,15,35,51,75})for(int y=144;y<183;y+=7)
            bar(x,y,1,3,shift(leather,18));
        for(int x=0;x<81;x+=6)bar(x,162,3,1,shift(leather,-22));
        // A collar line and uneven button track, a cuff or dyed hem.
        stripe(32,60,48,d.trim);stripe(80,48,32,d.trim);
        bar(44,43,8,1,shift(d.trim,7));
        bar(46,44,4,2,d.linen);
        for(int y=46;y<=55;y+=3){
            int x=mode==4?43+(y-46)/2:mode==3?44:47;
            put(x,y,shift(d.coat,-17));put(x+1,y,fringe);
        }
        if(mode==0||mode==3){
            stripe(80,45,32,leather);
            stripe(80,46,32,fringe);
        }
        if((index+1)%4==0){
            // Darning and a missing thread at the forearm.
            bar(94,44,3,5,shift(d.coat,-19));bar(95,45,1,3,d.trim);put(94,47,d.linen);
        }
        if((index+1)%7==0){
            // The side locks don't touch the upper edge of either eye.
            bar(16,19,1,6,d.hair);bar(30,19,2,4,d.hair);
        }
        if((index+1)%3==1)for(int x:new int[]{17,20,27,30})
            put(x,26+(x%3==2?1:0),shift(d.skin,-21));
        if((index+1)%9==0){
            bar(29,17,1,4,shift(d.hair,36));bar(30,18,1,3,shift(d.hair,20));
        }
        // Unique rain cape dyes. The hood has no opaque pixels in front
        // of the face; it is fitted and removed by RainWrap.
        weave(128,224,40,32,shift(d.coat,-24));
        weave(168,224,40,32,shift(d.coat,-7));
        weave(208,224,48,32,d.trim);
        stripe(168,233,32,shift(d.trim,-13));
    }
    // Sealed blue dispatch case and a merchant's oilskin bed roll.
    private static final Person[] NORTH={
        new Person(new Dyes("north",0xca8e64,0x412922,0x455c5f,0xe4cea0,0x314d6e,0xd5a557,0x213750,1),Brow.LOW,"8754312122233457",2,false),
        new Person(new Dyes("north",0xb46d4b,0x61351f,0x685233,0xd0ba88,0x566a46,0xab7d41,0x535e37,3),Brow.ARCH,"8654445533433457",1,true)
    };
    private static void writeNorth()throws Exception{
        for(int i=0;i<NORTH.length;i++){
            var w=new WayfarerWeave(18839+6113*i);
            var d=NORTH[i].dyes;
            w.face(d,i);w.suit(d,i);
            boolean seal=i==0;
            // A diagonal strap across the chest. Keep the lid atlas clear.
            for(int row=0;row<18;row++){
                int x=seal?41+row*2/3:53-row*2/3;
                w.bar(x,41+row,3,1,seal?0x553227:0x715134);
                if(row==6||row==9)w.bar(x,41+row,3,1,BRASS);
            }
            for(int x:new int[]{109,117})w.bar(x,234,2,14,shift(d.hat,-18));
            w.bar(110,238,7,6,seal?0xdfc586:0x8e6844);
            w.bar(112,239,3,4,seal?0xa43724:0x523423);
            w.bar(113,240,1,2,BRASS);
            if(!ImageIO.write(w.img,"png",DIR.resolve(seal?"northpost.png":"northpack.png").toFile()))
                throw new IllegalStateException("Missing PNG writer");
        }
    }
    private static void writeStalls()throws Exception{
        for(int i=0;i<STALLS.length;i++){
            var chart=new WayfarerWeave(10171+1597*i);
            var d=STALLS[i].dyes;
            chart.face(d,i);chart.suit(d,i);chart.shopWear(i);
            if(!ImageIO.write(chart.img,"png",DIR.resolve("stall"+(i+1)+".png").toFile()))
                throw new IllegalStateException("Missing PNG writer");
        }
    }
    private static Person person(String role,int index){
        if(role.equals("north"))return NORTH[index];
        if(role.equals("stall"))return STALLS[index];
        if(role.equals("pierlamp"))return WATCHERS[index];
        if(role.equals("sailmaker"))return SAILMAKER;
        if(role.equals("chandler"))return CHANDLER;
        if(role.equals("salter"))return COAST[0];
        if(role.equals("factor"))return COAST[1];
        if(role.equals("southwalk"))return SOUTH[index];
        if(role.equals("redwork"))return RIDGE[index];
        return switch(role){
            case "courier" -> PEOPLE[index==4?23:index];
            case "traveller" -> index==2?PEOPLE[24]:null;
            case "herb" -> PEOPLE[index==4?25:index==5?27:index+4];
            case "foreman" -> PEOPLE[index+8];
            case "netter" -> index<2?null:PEOPLE[index+11];
            case "porter" -> index<2?null:PEOPLE[index==7?26:index+16];
            default -> null;
        };
    }
    private void portrait(Person p,int id){
        var d=p.dyes;
        int skin=d.skin,hair=d.hair;
        if(p.aged){
            for(int x:new int[]{17,29}){
                bar(x,26,2,1,shift(skin,-26));put(x+1,27,shift(skin,-19));
            }
            if(!d.id.equals("courier")){
                bar(19,28,1,2,shift(skin,-20));bar(28,28,1,2,shift(skin,-20));
            }
        }
        if(d.id.equals("herb")&&id==1){
            for(int x:new int[]{17,19,21,26,27,29,30})put(x,26+(x*7%3),0xae674d);
            bar(17,20,2,3,shift(hair,8));
        }
        if(d.id.equals("foreman")&&id==1){
            for(int x:new int[]{18,27})bar(x,26,3,1,0xd88366);
            bar(23,26,2,1,0xd68465);
        }
        if(d.id.equals("foreman")&&id==2){
            bar(20,16,2,3,0xbeb7a8);bar(19,19,1,2,0x8c8379);
        }
        if(d.beard==4){
            bar(20,28,8,1,shift(hair,34));bar(19,29,3,1,hair);bar(26,29,3,1,hair);
            put(19,30,hair);put(28,30,hair);
        }
        // The eyelid layer is sampled before the eyes, including freckles.
        for(int x=0;x<16;x++)for(int y=0;y<4;y++)put(64+x,y,img.getRGB(16+x,23+y));
        for(int i=0;i<2;i++){
            int outer=i==0?18:29,dx=i==0?1:-1;
            int brow=p.brow==Brow.GREY?shift(hair,-16):shift(hair,-23);
            if(p.brow==Brow.GREY||d.beard==4)brow=shift(hair,19);
            for(int u=0;u<4;u++){
                int off=switch(p.brow){
                    case HIGH -> u<2?-1:0;
                    case DOWN -> u<2?1:0;
                    case GREY -> u==0?1:0;
                    case LOW -> u>1?1:0;
                    case ARCH -> u==1||u==2?-1:0;
                    default -> 0;
                };
                if(d.id.equals("stall")&&u<2&&((id+1)%3==i))off--;
                if(p.brow!=Brow.GREY||u<3)put(outer+dx*u,21+off,brow);
                if((p.brow==Brow.LEVEL&&p.aged||p.brow==Brow.LOW)&&u<3)
                    put(outer+dx*u,20+off,shift(brow,9));
            }
            int x=i==0?18:26,top=25-p.eyeDepth;
            int pupil=x+1;
            bar(x,top-1,4,1,shift(skin,p.aged?-48:-35));
            bar(x,top,4,26-top,d.id.equals("stall")?((skin>>16&255)<160?0xbba58d:0xd7c09f):0xe4cfac);
            bar(pupil,top,2,26-top,d.eyes);
            bar(pupil,top,2,1,0x332421);
            if(p.aged)bar(x+1,26,3,1,shift(skin,-20));
            bar(x+48,2,4,1,shift(hair,-20));
        }
    }
    private static final int HIDE=0x66412c,BRASS=0xdca855,IRON=0x66707a;
    private final BufferedImage img=new BufferedImage(256,256,BufferedImage.TYPE_INT_ARGB);
    private final int salt;
    private WayfarerWeave(int seed){salt=seed;}
    private static int channel(int v){return Math.min(255,Math.max(0,v));}
    private static int shift(int c,int d){
        return (channel((c>>16&255)+d)<<16)|(channel((c>>8&255)+d)<<8)|channel((c&255)+d);
    }
    private int fleck(int x,int y){
        int k=(x*32491+y*105731+salt*18833)*797003;
        k^=k>>>15;k*=138457;k^=k>>>11;
        return (k&15)-8;
    }
    private void put(int x,int y,int c){img.setRGB(x,y,0xff000000|c);}
    private void bar(int x,int y,int w,int h,int c){
        for(int i=x;i<x+w;i++)for(int j=y;j<y+h;j++)put(i,j,c);
    }
    private void weave(int x,int y,int w,int h,int color){
        for(int i=x;i<x+w;i++)for(int j=y;j<y+h;j++){
            int d=fleck(i,j)/2+fleck(i/3,j/2)+(j%3==0?2:0);
            put(i,j,shift(color,d));
        }
    }
    private void stripe(int x,int y,int w,int c){
        bar(x,y,w,1,shift(c,18));bar(x,y+1,w,1,c);bar(x,y+2,w,1,shift(c,-25));
    }
    private void stitch(int x,int y,int w,int c){
        for(int i=1;i<w;i+=3)bar(i+x,y,2,1,c);
    }
    private void face(Dyes d,int variant){
        Person p=person(d.id,variant);
        int tint=p==null?variant:0;
        int skin=shift(d.skin,-tint*15),hair=shift(d.hair,tint*15),iris=variant==0?d.eyes:0x67442e;
        // Top, underside, and a darker back with a stepped nape.
        weave(0,0,64,32,hair);
        weave(32,0,16,16,shift(skin,-29));
        for(int x=0;x<64;x++){
            int length=x<16?13-x/3:x<32?4:x<48?8+(x-32)/3:14;
            int k=length+Math.floorMod(fleck(x,6),2);
            bar(x,16+k,1,16-k,shift(skin,-16));
        }
        for(int x:new int[]{8,36}){
            bar(x,24,4,5,shift(skin,-23));bar(x+1,24,2,3,shift(skin,4));
            bar(x+1,25,1,2,shift(skin,-39));
        }
        int[] fringe=switch(d.id){
            case "courier" -> new int[]{6,4,4,3,2,2,2,3,4,3,3,3,2,3,4,7};
            case "foreman" -> new int[]{8,6,4,3,4,3,3,2,2,2,2,2,3,4,6,9};
            case "herb" -> new int[]{8,5,4,3,2,2,3,3,3,3,3,2,3,4,7,8};
            case "hand" -> new int[]{7,6,4,4,3,3,4,5,4,2,2,3,4,4,4,7};
            case "watch" -> new int[]{6,4,3,3,2,2,2,2,2,2,2,2,3,3,4,6};
            case "mate" -> new int[]{7,6,3,2,2,1,1,1,1,2,2,2,3,4,5,7};
            default -> new int[]{6,5,4,4,3,3,2,2,3,2,3,3,4,4,5,7};
        };
        for(int x=0;x<16;x++){
            int f=p==null?fringe[variant==0?x:15-x]:p.fringe.charAt(x)-'0';
            for(int y=f;y<16;y++){
                int light=(x==0||x==15?-15:0)+(y==f?-21:0)+(y==15?-23:0)+fleck(x,y)/3;
                put(x+16,y+16,shift(skin,light));
            }
        }
        // High cheekbones, lower eyelid shadows, warm nose bridge.
        for(int x:new int[]{18,26}){
            bar(x,26,4,1,shift(skin,-11));bar(x,27,3,1,shift(skin,-6));
        }
        bar(23,24,2,3,shift(skin,8));bar(24,25,1,2,shift(skin,-13));
        bar(23,27,2,1,shift(skin,-29));
        int beard=d.beard;
        if(beard>0&&beard!=4){
            for(int x=0;x<16;x++){
                int row=Math.min(x,15-x);
                int edge=beard==2?8+Math.min(6,row*2):11+Math.min(4,row);
                for(int y=edge;y<16;y++)put(16+x,16+y,shift(hair,9+fleck(x,y)));
            }
            if(beard!=3){
                bar(20,28,8,1,hair);bar(19,29,3,1,hair);bar(26,29,3,1,hair);
                put(19,30,hair);put(28,30,hair);
            }
            // Carry the jawline past the corners of the face to the ears.
            for(int x=0;x<8;x++){
                int y=beard==2?25+x/2:28+x/2;
                for(int j=y;j<32;j++){
                    int tone=shift(hair,3+fleck(x,j));
                    put(15-x,j,tone);put(32+x,j,tone);
                }
            }
        }
        int lip=beard==2?0x321b18:0x734032;
        bar(22,29,4,1,lip);
        if(d.id.equals("porter")){
            bar(21,30,5,1,0x784637);
            put(21,29,0x995d48);
        }
        if(d.id.equals("hand"))put(26,28,lip);
        if(d.id.equals("netter"))bar(22,30,5,1,shift(skin,-18));
        if(d.id.equals("traveller")){
            put(21,28,0x944f37);
            for(int x:new int[]{18,20,27,29})put(x,26+x%3,0xa16045);
        }
        if(d.id.equals("raider")){
            bar(27,21,1,6,0xa6533a);put(28,20,0x874736);
        }
        if(d.id.equals("pilot")||d.id.equals("porter")){
            bar(17,27,2,1,shift(skin,-24));bar(29,27,2,1,shift(skin,-24));
        }
        if(d.id.equals("mate")){
            // Salt at the temples, a split beard and weather lines.
            for(int x:new int[]{16,31}){
                bar(x,21,1,8,0xb09a7a);bar(x,25,1,2,0x99785f);
                int i=x==16?1:-1;
                bar(x+i,27,1,3,0x837163);bar(x+2*i,29,1,2,0x9c8d76);
            }
            bar(22,20,5,1,shift(skin,-22));
            for(int x:new int[]{21,22,25,26})put(x,31,0xa09179);
        }
        if(p!=null){
            portrait(p,variant);
            bar(64,6,4,2,0x45252a);bar(65,7,2,1,0x9d584a);
            return;
        }
        // The closing lids reuse the underlying cheek and temple colours.
        for(int x=0;x<16;x++)for(int y=0;y<4;y++)put(64+x,y,img.getRGB(16+x,23+y));
        for(int i=0;i<2;i++){
            int x=i==0?18:26;
            boolean low=d.id.equals("watch")||d.id.equals("raider")||d.id.equals("mate")&&i==0;
            boolean wide=d.id.equals("hand")||d.id.equals("traveller")||d.id.equals("herb");
            int corner=i==0?x+3:x;
            int brow=shift(hair,d.id.equals("pilot")?-39:-8);
            bar(x,21,4,1,brow);
            if(low)bar(i==0?x+2:x,22,2,1,brow);
            else put(i==0?x-1:x+4,22,brow);
            if(d.id.equals("netter")&&i==1)put(corner,20,brow);
            int top=wide?23:24;
            bar(x,top-1,4,1,shift(skin,-45));bar(x,top,4,26-top,0xf6e3be);
            int pupil=x+1;
            int eyeColor=d.id.equals("raider")&&i==1?0xaea68b:iris;
            bar(pupil,top,2,26-top,eyeColor);bar(pupil,top,2,1,0x302220);
            put(pupil,top,0xffefcf);
            bar(48+x,2,4,1,shift(hair,-9));
        }
        bar(64,6,4,2,0x45252a);bar(65,7,2,1,0x9d584a);
    }
    private void suit(Dyes d,int index){
        var named=person(d.id,index);
        int variant=named!=null?0:index;
        int coat=shift(d.coat,variant*12),trim=shift(d.trim,-variant*18);
        int leather=shift(HIDE,variant*12),metal=d.id.equals("raider")?0x62564b:IRON;
        // Standard humanoid chart, including mirrored limbs.
        weave(0,32,32,32,0x514238);
        weave(32,32,48,32,coat);
        weave(80,32,32,32,d.linen);
        for(int i=0;i<5;i++){
            int x=43+i,j=40+i;
            bar(x,j,10-2*i,1,d.linen);
            put(x-1,j,trim);put(53-i,j,trim);
        }
        for(int y=46;y<64;y++){
            bar(47,y,2,1,shift(coat,-23));if(y%4==0)put(48,y,BRASS);
        }
        for(int x:new int[]{40,54})bar(x,42,2,20,shift(coat,-17));
        stripe(32,61,48,trim);
        boolean pack=d.id.equals("traveller")||d.id.equals("porter")||d.id.equals("courier")||d.id.equals("herb")&&index!=5;
        if(pack)for(int x:new int[]{41,52}){
            bar(x,40,3,19,leather);bar(x,40,1,19,shift(leather,23));bar(x,47,3,2,BRASS);
        }
        if(d.id.equals("mate")){
            for(int y=46;y<56;y+=3){
                bar(43,y,10,1,trim);put(43,y,BRASS);put(52,y,BRASS);
            }
        }else if(!pack)for(int u=0;u<15;u++){
            bar(40+u,41+u,2,3,leather);put(40+u,41+u,shift(leather,23));
            if(u==6||u==9)bar(40+u,41+u,2,2,BRASS);
        }
        weave(80,32,32,15,coat);
        stripe(80,45,32,trim);
        if(d.id.equals("hand"))for(int y=49;y<=53;y+=3)bar(80,y,32,1,coat);
        if(d.id.equals("mate")){
            weave(80,48,32,6,coat);
            stripe(80,50,32,trim);
        }
        weave(80,54,32,10,d.skin);
        bar(88,60,8,1,shift(d.skin,-15));
        bar(88,62,8,2,shift(d.skin,-23));
        stripe(0,51,32,leather);
        // Swatches for solid hat, hair, coat, straps, metal, piping and rope.
        int[] swatches={d.hat,shift(leather,-17),d.hair,coat,d.linen,leather,
                metal,trim,BRASS,shift(metal,25),d.linen,0xa17e50};
        for(int i=0;i<swatches.length;i++){
            int col=i%3,row=i/3;
            int x=col==0?0:col==1?84:168;
            weave(x,64+40*row,col==2?88:84,40,swatches[i]);
        }
        // Mud-darkened apron, braided waist-belt, iron clasp.
        if(named!=null){
            int[] personal={d.hair,d.trim,d.hat,leather,d.linen,BRASS,0x9d5d36,0x808451,0x584336,0x9eaaad};
            for(int i=0;i<personal.length;i++)weave(88+32*(i%5),16*(i/5),32,16,personal[i]);
            if(d.id.equals("porter")||d.id.equals("foreman")||d.id.equals("salter")||d.id.equals("redwork")&&index==0){
                // Crate sides occupy a separate 64 x 32 patch of the chart.
                int board=index%2==0?0x905934:0x734326;
                weave(128,32,68,32,board);
                for(int y=44;y<64;y+=5){
                    bar(128,y,68,1,shift(board,-41));
                    bar(128,y+1,68,1,shift(board,22));
                }
                for(int x:new int[]{143,154,175,186}){
                    bar(x,46,2,13,0x44352a);
                    for(int y:new int[]{47,56})put(x,y,0xb9a37b);
                }
                bar(148,50,4,4,d.trim);bar(150,50,1,4,d.coat);bar(148,52,4,1,d.coat);
            }
            if(d.id.equals("herb")&&index==2){
                // Bald crown with a horseshoe of hair at the back and sides.
                weave(19,2,10,14,d.skin);
                weave(17,8,14,8,d.skin);
                bar(17,16,1,6,d.hair);bar(30,16,1,6,d.hair);
            }
        }
        weave(0,224,28,22,named!=null?shift(d.coat,-16):0x935f3d);
        bar(2,226,1,20,0x674529);bar(13,226,1,20,0x674529);
        bar(3,226,10,1,0xe0ac77);bar(4,234,8,6,0x745035);
        bar(4,234,8,1,0xbd8a58);stitch(3,243,10,0xdec18d);
        weave(32,224,48,12,shift(leather,-13));
        bar(40,232,16,1,shift(leather,22));bar(46,232,5,4,BRASS);bar(47,233,3,2,leather);
        weave(80,224,40,26,shift(leather,25));
        // The rear of the pack spans pixels 108..119.
        for(int x:new int[]{109,117}){
            bar(x,232,2,18,leather);bar(x,239,2,2,BRASS);
        }
        bar(108,246,12,1,leather);stitch(108,244,12,0xe4b87b);
        if(named!=null&&d.id.equals("courier")&&index==2){
            bar(111,239,5,5,0x896243);
            stitch(111,239,5,0xcfb58a);stitch(111,244,5,0xcfb58a);
        }
        weave(128,224,32,14,metal);
        stripe(128,235,32,shift(metal,-25));bar(136,232,8,1,shift(metal,49));
        for(int x:new int[]{136,143})put(x,235,BRASS);
        weave(168,224,32,12,leather);
        stripe(168,233,32,trim);bar(179,232,2,2,BRASS);
        weave(208,224,32,16,shift(leather,-11));
        stripe(208,232,32,leather);bar(208,238,32,2,0x332a26);
        bar(219,233,2,5,shift(leather,25));
        for(int y=233;y<237;y+=2)bar(218,y,4,1,0xc69d5d);
    }
    private void ridge(int index,Dyes d){
        int chalk=0xe2ceb1,rust=0x983e2e;
        if(index==0){
            // Break in one brow, turned sleeves and a broad sash.
            bar(20,20,1,3,d.skin);
            for(int i=0;i<32;i++)bar(80+i,49,1,5,shift(d.skin,fleck(i,49)));
            stripe(80,46,32,d.linen);stripe(32,58,48,rust);
            for(int x:new int[]{41,52})weave(x,40,3,17,HIDE);
        }else if(index==1){
            // Bald crown with hair behind the ears, ash on cheek and sleeves.
            weave(16,0,16,16,d.skin);
            for(int x=0;x<16;x++){
                int edge=3+(int)(Math.abs(x-7.5)*.54);
                for(int y=0;y<edge;y++)put(48+x,16+y,shift(d.skin,-10+fleck(x,y)));
                for(int j=0;j<2;j++){
                    int side=j==0?x:15-x;
                    int depth=side<3?3:side<9?5:7;
                    for(int y=0;y<depth;y++)put(j*32+x,16+y,shift(d.skin,-7+fleck(x,y)));
                }
            }
            for(int x:new int[]{16,17,19,20,28,29})put(x,26+(x%2),0x895e48);
            stripe(80,49,32,HIDE);
            for(int x=0;x<32;x++)for(int y=52;y<63;y++)
                if(fleck(x,y)<-2)put(80+x,y,shift(d.skin,-54));
            for(int x:new int[]{41,52})weave(x,40,3,21,d.trim);
        }else if(index==2){
            for(int x:new int[]{17,19,21,26,27,29,30})put(x,26+(x*13%3),0xb46f50);
            stripe(80,51,32,HIDE);bar(16,19,1,8,d.hair);
            for(int y=48;y<59;y+=3)bar(47,y,3,1,BRASS);
        }else if(index==3){
            // The livery continues over the back and hem.
            weave(32,40,16,24,d.coat);weave(48,40,16,24,d.linen);
            weave(64,40,8,24,d.coat);weave(72,40,8,24,d.linen);
            for(int i=0;i<16;i++){
                int y=47+Math.abs(7-i)/2;
                bar(40+i,y,1,3,i<8?chalk:rust);
                bar(64+i,y,1,3,i<8?chalk:rust);
            }
            for(int y=40;y<54;y+=2)for(int x=0;x<31;x+=3)
                bar(80+x+(y%4)/2,y,2,1,0x858782);
        }else if(index==4){
            put(18,27,0x965534);stripe(80,49,32,d.trim);
            for(int x:new int[]{41,53})bar(x,40,2,22,d.linen);
            for(int y=45;y<57;y+=3)bar(46,y,4,1,d.linen);
        }else{
            bar(17,21,1,6,shift(d.hair,21));bar(30,21,1,5,shift(d.hair,21));
            for(int x:new int[]{19,26})bar(x,26,3,1,shift(d.skin,-25));
            stripe(80,50,32,d.linen);stitch(80,49,32,BRASS);
            for(int y=46;y<60;y++)bar(46,y,4,1,shift(d.coat,-20));
            for(int y=46;y<60;y+=3)bar(47,y,2,1,0xc3995c);
        }
        // Red and chalk ridge stitch at the sleeve or the sash.
        if(index!=3){
            int y=index==0?59:43;
            for(int x=0;x<8;x++)bar((index==0?44:88)+x,y+Math.abs(3-x)/2,1,2,x<4?rust:chalk);
        }
    }

    private static void writeRidge(int v)throws Exception{
        var chart=new WayfarerWeave(2501+v);
        var d=RIDGE[v].dyes;
        chart.face(d,v);chart.suit(d,v);chart.ridge(v,d);
        if(!ImageIO.write(chart.img,"png",DIR.resolve(d.id+v+".png").toFile()))
            throw new IllegalStateException("Missing PNG writer");
    }
    private void street(int n,Dyes d){
        int almond=0xeee3cc,mark=0xa63d32,leather=0x6b4630;
        if(n==0){
            for(int x:new int[]{17,19,20,22,25,28,29,31})put(x,26+x%3,0xaa6840);
            stripe(80,48,32,d.coat);stripe(0,48,32,d.linen);
            for(int y=43;y<56;y+=4)bar(47,y,2,1,BRASS);
        }else if(n==1){
            for(int x:new int[]{17,27})bar(x,26,4,2,0xc97557);
            weave(80,32,32,19,d.linen);stripe(80,48,32,d.coat);
            for(int x:new int[]{42,52})bar(x,41,2,16,leather);
            for(int y=50;y<=58;y+=3){bar(46,y,4,1,almond);put(48,y,d.coat);}
        }else if(n==2){
            for(int x:new int[]{16,30})bar(x,26,2,1,shift(d.skin,-26));
            weave(32,44,48,13,d.coat);
            for(int y=44;y<57;y++)bar(46,y,4,1,shift(d.coat,-23));
            for(int y=45;y<57;y+=4)bar(47,y,2,1,BRASS);
            stripe(32,57,48,d.trim);
            stripe(80,51,32,d.trim);
        }else if(n==3){
            put(28,27,0x74452e);
            for(int x:new int[]{16,30})bar(x,20,2,7,d.hair);
            for(int y=0;y<14;y++){bar(53-y,42+y,2,1,leather);put(53-y,42+y,shift(leather,18));}
            stripe(80,49,32,d.linen);stripe(32,58,48,leather);
            bar(42,58,3,2,BRASS);
        }else{
            // Reserved surface of the water carrier's pail.
            weave(84,184,84,40,0x4f8184);
            for(int x:new int[]{95,97,104})bar(x,187+x%4,3,1,0x92b5b0);
            bar(27,20,1,3,d.skin);
            for(int x:new int[]{17,27})bar(x,26,4,2,shift(d.skin,-13));
            weave(80,32,32,24,d.skin);
            stripe(80,50,32,leather);stripe(80,37,32,d.linen);
            weave(0,32,32,19,d.trim);stripe(0,49,32,d.linen);
        }
        // Two-colour ridge motif, at the waist, sleeve, coat or collar.
        int x0=n==2?66:n==1?88:n==3?42:n==4?96:44;
        int y0=n==0?55:n==1?42:n==2?51:n==3?42:38;
        for(int i=0;i<8;i++){
            int y=y0+Math.min(Math.abs(2-i),Math.abs(5-i));
            bar(x0+i,y,1,2,mark);put(x0+i,y+2,almond);
        }
    }
    private static void writeStreet(int v)throws Exception{
        var chart=new WayfarerWeave(3059+v);
        var d=SOUTH[v].dyes;
        chart.face(d,v);chart.suit(d,v);chart.street(v,d);
        if(!ImageIO.write(chart.img,"png",DIR.resolve(d.id+v+".png").toFile()))
            throw new IllegalStateException("Missing PNG writer");
    }

    private void coast(int v,Dyes d){
        int white=0xe9ded6,cord=0xb79b6c;
        // Reserved working palette. In the lower squares the knot repeats
        // at the same interval on both ends of the belt.
        weave(168,184,84,40,cord);
        for(int y=184;y<224;y++)for(int x=168;x<252;x++)if((x+2*y)%7<2)put(x,y,0x846345);
        weave(84,144,84,40,d.trim);
        weave(84,104,84,40,d.linen);
        stripe(84,116,84,d.trim);
        stripe(84,118,84,white);
        stripe(80,47,32,d.trim);
        if(v==0){
            for(int x:new int[]{17,18,20,27,29,30})put(x,26+x%3,0x814032);
            weave(32,42,48,19,d.linen);
            stripe(32,60,48,white);
            weave(80,48,32,16,d.skin);
            // A plaited flat crown, waxed apron and salt on the bare forearms.
            for(int y=64;y<104;y++)for(int x=0;x<84;x++){
                if(y%4==0)put(x,y,0xac8643);
                else if((x+(y/4)*3)%8==0)put(x,y,0xf4d692);
            }
            weave(168,104,84,40,0x70452f);
            bar(168,119,84,1,0xb89368);
            for(int x:new int[]{12,29,42,56,65,70}){
                bar(168+x,111+x%4,1,6+x%6,0x89593a);
            }
            for(int i=0;i<22;i++){
                int x=(i*17+7)%32,y=(i*5+9)%9;
                put(80+x,49+y,white);
                put(84+x,114+(y%3),white);
            }
        }else{
            for(int x:new int[]{17,28})bar(x,27,3,1,0xd79372);
            weave(80,32,32,21,d.linen);
            weave(32,42,48,22,0x536873);
            for(int y=43;y<63;y+=4){
                bar(44,y,7,1,cord);
                put(44,y,BRASS);put(50,y,BRASS);
            }
            weave(0,104,84,40,d.coat);
            for(int x=1;x<84;x+=6){
                bar(x,104,1,40,0x536873);
                bar(x+1,104,1,40,0x869eaa);
            }
            stripe(0,122,84,d.trim);
            stripe(0,124,84,white);
            stripe(0,126,84,white);
            weave(0,32,32,19,0x536873);
        }
    }
    private static void writeCoast(int v)throws Exception{
        var chart=new WayfarerWeave(3329+v);
        var d=COAST[v].dyes;
        chart.face(d,0);chart.suit(d,0);chart.coast(v,d);
        if(!ImageIO.write(chart.img,"png",DIR.resolve(d.id+".png").toFile()))
            throw new IllegalStateException("Missing PNG writer");
    }

    private void chandler(Dyes d){
        // A dull flax apron with drips of tallow. Keep face, blink and mouth
        // samples in their normal locations on the shared face chart.
        for(int x:new int[]{17,27})bar(x+1,26,3,1,shift(d.skin,-20));
        weave(32,42,48,22,d.coat);
        weave(41,45,14,18,d.linen);
        for(int x:new int[]{42,52})bar(x,41,2,11,d.linen);
        stripe(80,51,32,d.trim);
        weave(0,32,32,16,d.trim);
        weave(0,64,84,40,d.hat);
        weave(84,64,84,40,0x553f34);
        // Distinct grain, warm lid edge and rope for the mould box.
        weave(168,104,84,40,0x79513a);
        for(int i=113;i<143;i+=5){
            bar(168,i,84,1,0x563529);
            bar(168,i+1,84,1,0x966643);
        }
        weave(0,144,84,40,0x956443);
        bar(0,153,84,1,0xbf8c56);
        weave(168,184,84,40,0xc5a66d);
        for(int y=184;y<224;y++)for(int x=168;x<252;x++)if((x+y)%5==0)put(x,y,0x998054);
        // Canvas patch and a few old wax spots on bindings and hem.
        for(int[] p:new int[][]{{101,123},{108,118},{110,120},{96,130},{48,59},{51,56}}){
            bar(p[0],p[1],2,1,0xf2dfaf);
            put(p[0],p[1]+1,0xe2cb96);
        }
    }
    private static void writeSailmaker()throws Exception{
        var chart=new WayfarerWeave(4405);
        var d=SAILMAKER.dyes;
        chart.face(d,0);chart.suit(d,0);
        for(int x:new int[]{17,28}){
            chart.bar(x,26,3,1,shift(d.skin,12));
            chart.bar(x,27,2,1,shift(d.skin,-21));
        }
        chart.weave(168,144,84,40,0xad633e);
        chart.bar(170,147,12,1,0xe59663);
        for(int x=90;x<157;x+=7)chart.bar(x,111,4,1,0x897556);
        if(!ImageIO.write(chart.img,"png",DIR.resolve("sailmaker.png").toFile()))
            throw new IllegalStateException("Missing PNG writer");
    }
    private static void writeChandler()throws Exception{
        var chart=new WayfarerWeave(3163);
        var d=CHANDLER.dyes;
        chart.face(d,0);chart.suit(d,0);chart.chandler(d);
        if(!ImageIO.write(chart.img,"png",DIR.resolve("chandler.png").toFile()))
            throw new IllegalStateException("Missing PNG writer");
    }

    // Five working silhouettes. Dyed bands stay small and legible by a lamp.
    private void rounds(int port,Person person){
        var d=person.dyes;
        int skin=d.skin,coat=d.coat,hair=d.hair,trim=d.trim;
        int hide=port==8?0x412b25:port==7?0x74402a:0x6a422e;
        int collar=switch(port){case 4->0xa0977e;case 5->trim;case 6->0x67432b;case 8->0x80442f;default->coat;};
        weave(0,32,32,19,port==6?0x574734:shift(coat,-21));
        weave(32,32,48,32,coat);
        weave(80,32,32,15,coat);
        weave(80,47,32,7,d.linen);
        weave(0,64,80,40,d.hat);
        weave(84,64,80,40,shift(coat,-17));
        weave(168,64,80,40,hair);
        weave(84,144,80,40,port==4?0x94765b:port==5?0x6c292d:port==6?0x77512e:trim);
        weave(172,104,26,20,hide);
        weave(172,144,13,9,0xba8241);
        bar(174,146,3,1,0xf3ce79);
        weave(168,224,32,12,port==4?0xa09176:hide);
        stripe(168,232,32,port==5?d.linen:trim);
        weave(208,224,32,16,port==5?0x99866c:shift(hide,-15));
        bar(208,238,32,2,0x302722);
        for(int i=0;i<4;i++){
            bar(43+i,40+i,10-2*i,1,d.linen);
            put(42+i,40+i,trim);put(53-i,40+i,trim);
        }
        for(int i:new int[]{40,54})bar(i,47,2,14,shift(coat,-14));
        bar(47,44,2,19,shift(coat,-25));
        for(int y=46;y<63;y+=4)bar(48,y,1,1,BRASS);
        stripe(32,62,48,shift(trim,-19));
        // Dedicated patches for the fur, braid, flat cap, straw and lanyard.
        weave(124,32,80,28,collar);
        weave(0,104,72,40,shift(coat,-9));
        weave(164,0,64,24,port==6?d.hat:port==7?hair:d.trim);
        weave(228,0,24,24,port==7?0xb87e33:hide);
        weave(124,0,40,28,port==7?0xc39558:trim);
        switch(port){
            case 4 -> {
                // Weathered, silver sideburns and untidy square beard.
                bar(18,27,1,3,shift(hair,-23));bar(29,27,1,3,hair);
                for(int x=18;x<30;x++)bar(x,30+(x%4==0?1:0),1,x%4==0?1:2,shift(hair,x%3*11-14));
                bar(20,28,3,1,hair);bar(25,28,3,1,hair);
                for(int x=126;x<199;x+=4){
                    int n=2+(x/4)%4;
                    bar(x,43,2,n,0x766552);put(x+1,42,0xcab98f);
                }
                for(int y=233;y<238;y+=2)stitch(208,y,32,0xb18f61);
                bar(41,44,14,1,trim);
                for(int x=43;x<54;x+=3)bar(x,60,1,2,trim);
            }
            case 5 -> {
                // Slanting scarf, limestone cuffs and deep vertical pleats.
                bar(17,26,3,1,0x9a573d);bar(28,26,3,1,0x9a573d);
                bar(22,29,4,1,0x7e3430);put(26,28,0x7e3430);
                bar(17,20,1,4,hair);bar(30,19,1,3,hair);
                for(int x=40;x<=55;x++){
                    int y=40+(55-x)/2;
                    bar(x,y,1,4,trim);put(x,y+3,0xc58365);
                }
                for(int x=2;x<32;x+=4)bar(x,34,1,16,0x442d2b);
                stitch(0,83,64,d.linen);stitch(84,161,64,0xd5b081);
                stripe(168,229,32,shift(d.linen,-29));
            }
            case 6 -> {
                // Rolled sleeves, salt-stiff leather apron and copper rivets.
                bar(22,26,4,1,0xbf6042);bar(23,27,2,1,0x8d442d);
                for(int x:new int[]{17,28})bar(x,27,3,1,0xba583a);
                weave(80,34,32,15,d.linen);stripe(80,47,32,0x9c8b70);
                weave(80,50,32,4,skin);weave(0,224,28,24,hide);
                for(int y:new int[]{230,232})bar(5,y,8,1,0x936448);
                for(int x:new int[]{42,52}){bar(x,40,2,9,hide);put(x,44,BRASS);}
                for(int y=1;y<22;y+=3)stitch(164,y,64,0xe1b576);
                for(int x=209;x<239;x+=4)bar(x,235+x%3,2,1,0xb5a781);
            }
            case 7 -> {
                // Freckles, copper side plait, deck cord, short blue jacket.
                for(int x:new int[]{17,18,20,21,25,27,29,30})put(x,26+(x*5)%3,0xb46a49);
                bar(22,29,4,1,0x93462f);put(21,28,0xa2583e);
                bar(16,20,2,6,hair);bar(30,20,2,3,hair);
                bar(168,81,64,2,trim);stitch(168,81,64,0xf0cb86);
                for(int y=0;y<22;y+=4){
                    stitch(164,y,60,0xc76e38);stitch(165,y+2,60,0x75351e);
                    stitch(124,y+1,40,0x95613c);
                }
                for(int i=0;i<15;i++){
                    bar(40+i,40+i,2,3,hide);
                    put(40+i,41+i,0xaa7953);
                }
                stripe(80,46,32,trim);
                weave(0,32,32,17,0x52443a);
            }
            case 8 -> {
                // Square collar, paired clasps and polished high boots.
                bar(23,25,1,3,0xe3a979);bar(25,26,1,2,0xa86446);
                put(24,27,0x874831);bar(21,28,6,1,shift(hair,-3));
                for(int x:new int[]{44,51})bar(x,44,1,18,trim);
                for(int y=46;y<57;y+=4){
                    bar(45,y,6,1,0x986031);put(46,y,BRASS);put(50,y,BRASS);
                }
                stripe(124,43,80,trim);bar(208,232,32,1,0x96684a);
                for(int x=210;x<240;x+=8)bar(x,233,1,5,0x694836);
            }
        }
        // A narrow reflected edge on the lantern side.
        bar(31,26,1,2,shift(skin,12));bar(55,51,1,5,shift(coat,12));
        bar(95,49,1,5,shift(d.linen,12));
    }
    private static void writeRound(int p)throws Exception{
        var chart=new WayfarerWeave(9600+17*p);
        var person=WATCHERS[p-4];
        chart.face(person.dyes,p-4);chart.suit(person.dyes,p-4);
        chart.rounds(p,person);
        if(!ImageIO.write(chart.img,"png",DIR.resolve("pierlamp"+p+".png").toFile()))
            throw new IllegalStateException("Missing PNG writer");
    }

    public static void main(String[] args)throws Exception{
        Files.createDirectories(DIR);
        boolean northOnly=args.length==1&&args[0].equals("--north");
        if(args.length==0||northOnly)writeNorth();
        if(northOnly)return;
        boolean stallOnly=args.length==1&&args[0].equals("--stalls");
        if(args.length==0||stallOnly)writeStalls();
        if(stallOnly)return;
        boolean lampsOnly=args.length==1&&args[0].equals("--pierlamp");
        if(args.length==0||lampsOnly)for(int p=4;p<=8;p++)writeRound(p);
        if(lampsOnly)return;
        boolean coastOnly=args.length==1&&args[0].equals("--saltstreet");
        if(args.length==0||coastOnly)for(int i=0;i<COAST.length;i++)writeCoast(i);
        if(coastOnly)return;
        boolean sailOnly=args.length==1&&args[0].equals("--sailmaker");
        if(args.length==0||sailOnly)writeSailmaker();
        if(sailOnly)return;
        boolean guestOnly=args.length==1&&args[0].equals("--chandler");
        if(args.length==0||guestOnly)writeChandler();
        if(guestOnly)return;
        boolean streetOnly=args.length==1&&args[0].equals("--southwalk");
        if(args.length==0||streetOnly)for(int i=0;i<SOUTH.length;i++)writeStreet(i);
        if(streetOnly)return;
        for(int i=0;i<RIDGE.length;i++)writeRidge(i);
        if(args.length==1&&args[0].equals("--redwork"))return;
        for(int i=0;i<JOBS.length;i++){
            int count=switch(JOBS[i].id){
                case "foreman","courier" -> 5;
                case "netter" -> 7;
                case "porter" -> 8;
                case "herb" -> 6;
                case "traveller" -> 3;
                default -> 2;
            };
            for(int v=0;v<count;v++)write(i,v);
        }
    }
    private static void write(int i,int v)throws Exception{
        var chart=new WayfarerWeave(i*113+v);
        var person=person(JOBS[i].id,v);
        var data=person==null?JOBS[i]:person.dyes;
        chart.face(data,v);chart.suit(data,v);
        if(!ImageIO.write(chart.img,"png",DIR.resolve(data.id+v+".png").toFile()))
            throw new IllegalStateException("Missing PNG writer");
    }
}
