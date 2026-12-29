package cn.crownatlas;

import static cn.crownatlas.Landfall.Kind.*;
import static cn.crownatlas.Landfall.Detail.*;

/** Landmarks off the five pilot channels, three sea legs and the mouths
 * of the northern, southern and eastern rivers. No berths or ship AI. */
final class Offing {
    private Offing(){}
    static final Landfall[] ALL={
        new Landfall(1,-8842,-16561,1,23,19,SLATE,25,-1,CAIRN), // P4
        new Landfall(2,3829,-15198,3,23,19,FIR,13,2,NONE), // P5
        new Landfall(3,3452,-16287,1,23,19,FANG,34,1,NONE), // P5
        new Landfall(4,-16199,13409,3,39,15,STRAND,5,-1,POSTS), // P6
        new Landfall(5,-16583,14382,1,23,19,SALT,17,1,CRANE), // P6
        new Landfall(6,-16154,15419,3,23,19,ARCHIPELAGO,9,1,NONE), // P6
        new Landfall(7,-16507,16511,1,23,19,OCHRE,18,-1,STEPS), // P6
        new Landfall(8,-12447,13106,1,23,19,TWIN,31,1,SPAR), // P7
        new Landfall(9,-12252,14084,3,23,19,STRAND,6,-3,NET), // P7
        new Landfall(10,-12293,15096,1,23,19,SHEAR,26,3,NONE), // P7
        new Landfall(11,-12261,16213,3,23,19,OCHRE,11,3,TREE), // P7
        new Landfall(12,-9528,16567,3,23,19,CROWN,18,-2,RUIN), // P8
        new Landfall(13,-7396,-17303,0,23,19,ICE,16,1,NONE), // S45
        new Landfall(14,-5300,-17269,2,23,19,FANG,39,-3,NONE), // S45
        new Landfall(15,-4154,-17162,0,23,19,RIFT,21,2,NONE), // S45
        new Landfall(16,-2007,-17115,2,23,19,FIR,8,-3,TRIPOD), // S45
        new Landfall(17,-168,-17079,0,23,19,BASALT,18,3,NONE), // S45
        new Landfall(18,809,-17543,2,23,19,SLATE,23,3,NONE), // S45
        new Landfall(19,2649,-17218,0,23,19,ICE,8,-3,NONE), // S45
        new Landfall(20,-14681,17036,2,39,15,STRAND,4,3,NONE), // S67
        new Landfall(21,-13006,17340,0,23,19,SALT,25,-2,NONE), // S67
        new Landfall(22,-11499,16914,2,23,19,ARCHIPELAGO,11,-3,POLE), // S78
        new Landfall(23,5898,-15149,1,23,19,SHEAR,16,-1,NONE), // RN
        new Landfall(24,6123,-16775,3,23,19,TWIN,27,-3,NONE), // RN
        new Landfall(25,5705,16569,3,23,19,RIFT,18,-1,TREE), // RS
        new Landfall(26,21630,-2081,0,34,34,CONE,44,1,NONE), // RE
        new Landfall(27,12471,-1820,2,23,19,BASALT,22,-1,NONE), // RE
    };
}
