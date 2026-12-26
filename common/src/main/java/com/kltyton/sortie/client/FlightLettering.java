package com.kltyton.sortie.client;

import java.awt.*;
import java.awt.geom.*;
import java.util.HashMap;
import java.util.Map;

/** Stroke drawings for the deck displays. One cap height is 100 design units. */
final class FlightLettering {
    private record Glyph(int advance,Shape shape){}
    private static final Map<Character,Glyph> GLYPHS=new HashMap<>();
    private static final BasicStroke PEN=new BasicStroke(12.3f,BasicStroke.CAP_BUTT,BasicStroke.JOIN_MITER,3);
    private static void glyph(char c,int step,String commands){
        Path2D.Float p=new Path2D.Float();
        if(!commands.isEmpty()){
            var items=commands.split(" ");
            for(int i=0;i<items.length;){
                String command=items[i++];
                int x=Integer.parseInt(items[i++]),y=Integer.parseInt(items[i++]);
                if(command.equals("M"))p.moveTo(x,y);
                else if(command.equals("Q"))p.quadTo(x,y,Integer.parseInt(items[i++]),Integer.parseInt(items[i++]));
                else p.lineTo(x,y);
            }
        }
        GLYPHS.put(c,new Glyph(step,PEN.createStrokedShape(p)));
    }
    static {
        glyph(' ',45,"");
        glyph('A',94,"M 6 100 L 39 6 L 47 6 L 80 100 M 17 69 L 69 69");
        glyph('B',88,"M 9 100 L 9 6 L 47 6 Q 68 6 68 27 Q 68 49 46 49 L 9 49 M 46 49 Q 71 49 71 71 Q 71 94 48 94 L 9 94");
        glyph('C',88,"M 71 31 Q 71 6 43 6 L 35 6 Q 8 6 8 34 L 8 66 Q 8 94 35 94 L 43 94 Q 71 94 71 69");
        glyph('D',89,"M 9 100 L 9 6 L 42 6 Q 72 6 72 38 L 72 62 Q 72 94 42 94 L 9 94");
        glyph('E',81,"M 68 6 L 9 6 L 9 94 L 68 94 M 9 49 L 64 49");
        glyph('F',81,"M 69 6 L 9 6 L 9 100 M 9 49 L 64 49");
        glyph('G',90,"M 71 30 Q 71 6 45 6 L 35 6 Q 8 6 8 34 L 8 66 Q 8 94 35 94 L 44 94 Q 71 94 71 70 L 71 54 L 41 54");
        glyph('H',91,"M 9 0 L 9 100 M 74 0 L 74 100 M 9 48 L 74 48");
        glyph('I',68,"M 3 6 L 55 6 M 29 6 L 29 94 M 3 94 L 55 94");
        glyph('J',80,"M 6 66 Q 6 94 34 94 Q 63 94 63 66 L 63 0");
        glyph('K',88,"M 9 0 L 9 100 M 73 2 L 10 64 M 36 38 L 74 98");
        glyph('L',77,"M 9 0 L 9 94 L 66 94");
        glyph('M',105,"M 8 100 L 8 6 L 15 6 L 48 76 L 81 6 L 88 6 L 88 100");
        glyph('N',92,"M 9 100 L 9 6 L 15 6 L 68 94 L 75 94 L 75 0");
        String oval="M 8 35 Q 8 6 36 6 L 44 6 Q 72 6 72 35 L 72 65 Q 72 94 44 94 L 36 94 Q 8 94 8 65 L 8 34";
        glyph('O',90,oval);
        glyph('P',86,"M 9 100 L 9 6 L 46 6 Q 70 6 70 31 Q 70 55 46 55 L 9 55");
        glyph('Q',91,oval+" M 49 71 L 78 101");
        glyph('R',88,"M 9 100 L 9 6 L 47 6 Q 70 6 70 30 Q 70 52 47 52 L 9 52 M 44 52 L 72 99");
        glyph('S',85,"M 68 29 Q 68 6 40 6 L 34 6 Q 9 6 9 27 Q 9 45 32 48 L 47 51 Q 69 54 69 72 Q 69 94 43 94 L 34 94 Q 7 94 7 70");
        glyph('T',87,"M 2 6 L 76 6 M 39 6 L 39 100");
        glyph('U',90,"M 9 0 L 9 66 Q 9 94 37 94 L 44 94 Q 72 94 72 66 L 72 0");
        glyph('V',91,"M 6 1 L 38 94 L 45 94 L 77 1");
        glyph('W',112,"M 7 1 L 24 94 L 31 94 L 52 26 L 73 94 L 80 94 L 97 1");
        glyph('X',90,"M 8 3 L 72 97 M 72 3 L 8 97");
        glyph('Y',90,"M 6 3 L 41 54 L 76 3 M 41 54 L 41 100");
        glyph('Z',84,"M 6 6 L 68 6 L 68 10 L 7 90 L 7 94 L 70 94");
        glyph('0',88,oval);
        glyph('1',69,"M 10 27 L 33 6 L 38 6 L 38 94 M 8 94 L 61 94");
        glyph('2',86,"M 8 31 Q 8 6 38 6 Q 68 6 68 29 Q 68 44 51 53 L 21 69 Q 8 76 8 94 L 71 94");
        glyph('3',86,"M 8 25 Q 8 6 37 6 Q 67 6 67 28 Q 67 49 43 49 L 27 49 M 43 49 Q 70 49 70 71 Q 70 94 38 94 Q 8 94 8 73");
        glyph('4',88,"M 57 100 L 57 6 L 50 6 L 7 65 L 7 70 L 78 70");
        glyph('5',86,"M 68 6 L 11 6 L 9 47 Q 20 39 39 39 Q 70 39 70 67 Q 70 94 39 94 Q 8 94 8 73");
        glyph('6',86,"M 67 25 Q 67 6 39 6 Q 8 6 8 38 L 8 66 Q 8 94 39 94 Q 69 94 69 67 Q 69 41 40 41 Q 8 41 8 63");
        glyph('7',82,"M 4 6 L 67 6 L 67 11 L 22 99");
        glyph('8',86,"M 39 49 Q 10 49 10 28 Q 10 6 39 6 Q 68 6 68 28 Q 68 49 39 49 Q 8 49 8 71 Q 8 94 39 94 Q 70 94 70 71 Q 70 49 39 49");
        glyph('9',86,"M 9 75 Q 9 94 38 94 Q 69 94 69 62 L 69 34 Q 69 6 38 6 Q 8 6 8 33 Q 8 59 38 59 Q 69 59 69 37");
        glyph('-',56,"M 6 56 L 42 56");
        glyph('/',62,"M 6 106 L 49 -6");
        glyph('[',42,"M 32 0 L 11 0 L 11 101 L 32 101");
        glyph(']',42,"M 1 0 L 22 0 L 22 101 L 1 101");
        glyph('.',34,"M 11 83 L 11 99");
        glyph('×',65,"M 8 32 L 49 77 M 49 32 L 8 77");
        glyph('≡',76,"M 6 18 L 67 18 M 6 47 L 48 47 M 6 76 L 29 76");
    }
    static boolean supports(String s){for(int i=0;i<s.length();i++)if(!GLYPHS.containsKey(s.charAt(i)))return false;return true;}
    private static double scale(int size){return size*.00721;}
    static int width(String s,int size){
        int w=0;for(int i=0;i<s.length();i++)w+=GLYPHS.get(s.charAt(i)).advance;
        return (int)Math.round(w*scale(size));
    }
    static void draw(Graphics2D g,String s,int x,int y,int size){
        var old=g.getTransform();double k=scale(size);
        g.translate(x,y-100*k);g.scale(k,k);
        for(int i=0;i<s.length();i++){
            Glyph glyph=GLYPHS.get(s.charAt(i));g.fill(glyph.shape);g.translate(glyph.advance,0);
        }
        g.setTransform(old);
    }
}
