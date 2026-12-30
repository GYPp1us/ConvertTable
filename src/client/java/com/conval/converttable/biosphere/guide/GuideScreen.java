package com.conval.converttable.biosphere.guide;

import com.conval.converttable.biosphere.core.ClimateWire;
import com.example.converttable.ConvertTable;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/** A little field atlas: the verso indexes the material, the recto teaches or lists the real biome key. */
public final class GuideScreen extends Screen {
    static final int INK=0xff302419, SECOND=0xff453321, RULE=0xff795830;
    static final String[] ART={"snow_rites","leading_the_seed","three_frontiers","armillary","stones_and_transfer"};
    static final int[] PARAGRAPHS={4,3,5,4,5};
    static final Identifier BOOK=texture("arcanum_valama");
    final ClimateWire.Catalog catalog;
    record Line(FormattedCharSequence text,boolean secondary) {}
    record Page(int chapter,String id,Component title,Component caption,Component heading,List<Line> lines) {}
    final List<Page> pages=new ArrayList<>();
    private String bookmark;
    private int n,x,y;
    static Component t(String key,Object... args){return Component.translatable("snowbook.convert_table."+key,args);}
    static Identifier texture(String name){return ConvertTable.id("textures/gui/frost/"+name+".png");}
    static String nice(String key){int c=key.indexOf(':');return (c<0?key:key.substring(c+1)).replace('_',' ');}
    static Component place(String type,String id) {return Component.translatableWithFallback("climate.convert_table."+type+"."+id,nice(id));}
    static Component item(String id) {var i=Identifier.tryParse(id);return i==null?Component.literal(nice(id)):BuiltInRegistries.ITEM.get(i).map(h->h.value().getDefaultInstance().getHoverName()).orElse(Component.literal(nice(id)));}
    static Component biome(String id) {var i=Identifier.tryParse(id);return i==null?Component.literal(nice(id)):Component.translatableWithFallback(i.toLanguageKey("biome"),nice(id));}
    private static final Path MARK=FabricLoader.getInstance().getConfigDir().resolve("convert-table-field-guide.page");
    public GuideScreen(ClimateWire.Catalog data){super(t("book"));catalog=data;bookmark=readBookmark();}
    private static String readBookmark() {
        if(!Files.exists(MARK))return "";
        try {if(Files.size(MARK)>512)return "";return Files.readString(MARK,StandardCharsets.UTF_8).strip();}
        catch(IOException ex){LogUtils.getLogger().warn("Could not read the snow field guide bookmark",ex);return "";}
    }
    private void saveBookmark() {
        String key=pages.get(n).id();if(key.equals(bookmark))return;
        try {Files.createDirectories(MARK.getParent());Path tmp=Files.createTempFile(MARK.getParent(),"field-guide-",".page");
            try {Files.writeString(tmp,key,StandardCharsets.UTF_8);try {Files.move(tmp,MARK,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
                catch(AtomicMoveNotSupportedException ex){Files.move(tmp,MARK,StandardCopyOption.REPLACE_EXISTING);}}
            finally{Files.deleteIfExists(tmp);}
            bookmark=key;
        } catch(IOException ex){LogUtils.getLogger().warn("Could not persist the snow field guide bookmark",ex);}
    }
    @Override protected void init() {
        x=(width-276)/2;y=(height-205)/2;
        pages.clear();
        for(int ch=0;ch<5;ch++){
            Component title=t("c"+ch+".title"), cap=t("c"+ch+".cap");
            List<Line> lines=new ArrayList<>();
            for(int p=0;p<PARAGRAPHS[ch];p++){append(lines,t("c"+ch+".p"+p),false); if(p+1<PARAGRAPHS[ch])gap(lines);}
            add(ch,"chapter-"+ch,title,cap,t("c"+ch+".heading"),lines);
            if(ch==3)for(var group:catalog.pools()){
                var rows=new ArrayList<Line>();
                for(var member:group.members()){
                    append(rows,item(member.item()),false);
                    append(rows,t("leads",biome(member.biome())),true);gap(rows);
                }
                add(ch,"climate-"+group.id(),place("pool",group.id()),place("land",group.terrain()),t("keys"),rows);
            }
        }
        n=0;for(int p=0;p<pages.size();p++)if(pages.get(p).id().equals(bookmark)){n=p;break;}
        controls();
    }
    private void append(List<Line> lines,Component c,boolean secondary){for(var l:font.split(c,104))lines.add(new Line(l,secondary));}
    private static void gap(List<Line> lines){lines.add(new Line(null,false));}
    // Preserve entire text at every font, including added data-pack item/biome names. Never ellipsise a lesson.
    private void add(int ch,String key,Component title,Component cap,Component heading,List<Line> body){
        int from=0,part=0;
        do {int to=from,height=0;
            while(to<body.size()){int next=body.get(to).text()==null?3:11;if(height+next>105)break;height+=next;to++;}
            while(to>from&&body.get(to-1).text()==null)to--;
            pages.add(new Page(ch,key+":"+part++,title,cap,heading,List.copyOf(body.subList(from,to))));
            from=to;while(from<body.size()&&body.get(from).text()==null)from++;
        }while(from<body.size());
    }
    private void controls(){
        clearWidgets();
        Page current=pages.get(n);
        addRenderableWidget(new InkKey(x+14,y+155,22,14,Component.literal("‹"),t("prev"),n>0,()->turn(n-1),false));
        addRenderableWidget(new InkKey(x+239,y+155,22,14,Component.literal("›"),t("next"),n+1<pages.size(),()->turn(n+1),false));
        String[] roman={"I","II","III","IV","V"};
        for(int i=0;i<5;i++){final int c=i;addRenderableWidget(new InkKey(x+56+33*i,y+184,31,15,Component.literal(roman[i]),t("c"+i+".title"),true,()->{
            for(int k=0;k<pages.size();k++)if(pages.get(k).chapter()==c){turn(k);return;}
        },current.chapter()==i));}
    }
    private final class InkKey extends Button {
        final Component face;final boolean selected;
        InkKey(int x,int y,int w,int h,Component face,Component name,boolean active,Runnable action,boolean selected){
            super(x,y,w,h,name,b->action.run(),DEFAULT_NARRATION);this.face=face;this.selected=selected;this.active=active;setTooltip(Tooltip.create(name));}
        protected void extractContents(GuiGraphicsExtractor g){int c=selected?0xff442d1f:0xffdfc093;
            if(!active)return;
            g.fill(getX()+1,getY()+1,getRight()-1,getBottom()-1,c);
            g.outline(getX(),getY(),getWidth(),getHeight(),isFocused()||isHovered()?0xff160f0a:0xff87683f);
            g.text(font,face,getX()+(getWidth()-font.width(face))/2,getY()+(getHeight()-8)/2,selected?0xfff9e6c2:INK,false);
        }
    }
    void turn(int at){if(at>=0&&at<pages.size()&&n!=at){n=at;saveBookmark();controls();}}
    @Override public boolean keyPressed(KeyEvent e){if(e.isLeft()||e.isRight()){turn(n+(e.isLeft()?-1:1));return true;}return super.keyPressed(e);}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        var p=pages.get(n);g.blit(GuiPipeline.TEXTURED,BOOK,x,y,0,0,276,188,276,188);
        String folio=(n+1)+" / "+pages.size();
        g.text(font,t("section","ⅠⅡⅢⅣⅤ".substring(p.chapter(),p.chapter()+1)),x+14,y+17,SECOND,false);
        int ly=y+30;for(var l:font.split(p.title(),106)){g.text(font,l,x+14,ly,INK,false);ly+=10;}
        g.blit(GuiPipeline.TEXTURED,texture("woodcuts/"+ART[p.chapter()]),x+13,y+53,0,0,112,84,112,84);
        int cy=y+139;for(var l:font.split(p.caption(),108)){g.text(font,l,x+15,cy,SECOND,false);cy+=10;}
        g.text(font,p.heading(),x+152,y+24,INK,false);g.fill(x+152,y+38,x+255,y+39,RULE);
        int yy=y+46;for(var l:p.lines()){if(l.text()==null){yy+=3;continue;}g.text(font,l.text(),x+152,yy,l.secondary()?SECOND:INK,false);yy+=11;}
        g.text(font,folio,x+189-font.width(folio)/2,y+160,SECOND,false);
        super.extractRenderState(g);
    }
    public String pageId(){return pages.get(n).id();}
    public int pageCount(){return pages.size();}
}
