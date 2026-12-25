package dev.sablelife.client;

import dev.sablelife.module.HeldItemFilter;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import java.util.*;
import java.util.function.Consumer;

/** Local draft. Only Apply sends the complete bounded selection for the original row and revision. */
final class HeldItemPickerScreen extends Screen {
    private record Entry(ResourceLocation id, String label, String search) {}
    private final Screen parent;
    private final Consumer<String> commit;
    private final Map<ResourceLocation,Entry> entries = new LinkedHashMap<>();
    private final Set<ResourceLocation> selected;
    private final List<Button> left = new ArrayList<>(), right = new ArrayList<>();
    private List<Entry> results;
    private Button previous, next, previousSelected, nextSelected;
    private int page, selectedPage, rows, x, y, w, h;
    private String query = "";

    HeldItemPickerScreen(Screen parent, Set<ResourceLocation> ids, Consumer<String> commit) {
        super(tr("items"));
        this.parent = parent;
        this.commit = commit;
        selected = new LinkedHashSet<>(ids);
        for (var item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR) continue;
            var id = BuiltInRegistries.ITEM.getKey(item);
            if (id.toString().length() > HeldItemFilter.ID_LENGTH) continue;
            String name = id.toString();
            try {
                name = Component.translatable(item.getDescriptionId()).getString();
            } catch (RuntimeException | LinkageError ex) {
                com.mojang.logging.LogUtils.getLogger().warn("Cannot read item name for {}", id, ex);
            }
            entries.put(id,new Entry(id,name,(name+" "+id).toLowerCase(Locale.ROOT)));
        }
    }

    private static Component tr(String key) { return Component.translatable("signal_rules.sablelife."+key); }
    private Button button(Component label, int dx, int dy, int width, Runnable click) {
        return addRenderableWidget(LifeUiStyle.button(label,x+dx,y+dy,width,18,click));
    }

    @Override protected void init() {
        w=Math.min(480,width-12); h=Math.min(350,height-12);
        x=(width-w)/2; y=(height-h)/2;
        rows=Math.max(1,(h-90)/22);
        left.clear(); right.clear();
        button(tr("back"),w-136,7,60,this::onClose);
        button(Component.translatable("gui.done"),w-70,7,62,()->{
            commit.accept(String.join(",",selected.stream().map(ResourceLocation::toString).toList()));
            onClose();
        });
        var hint=tr("item_search");
        var search=addRenderableWidget(new EditBox(font,x+8,y+33,w/2-14,18,hint));
        search.setHint(hint);
        search.setMaxLength(80);
        search.setValue(query);
        search.setResponder(text->{query=text;page=0;filter();});
        for(int i=0;i<rows;i++) {
            int slot=i;
            left.add(button(Component.empty(),8,57+i*22,w/2-14,()->{
                selected.add(results.get(page*rows+slot).id());
                selectedPage=(selected.size()-1)/rows;
                refresh();
            }));
            right.add(button(Component.empty(),w/2+6,57+i*22,w/2-14,()->{
                selected.remove(List.copyOf(selected).get(selectedPage*rows+slot));
                refresh();
            }));
        }
        previous=button(Component.literal("<"),8,h-26,26,()->{page--;refresh();});
        next=button(Component.literal(">"),w/2-32,h-26,26,()->{page++;refresh();});
        previousSelected=button(Component.literal("<"),w/2+6,h-26,26,()->{selectedPage--;refresh();});
        nextSelected=button(Component.literal(">"),w-34,h-26,26,()->{selectedPage++;refresh();});
        filter();
        setInitialFocus(search);
    }

    private void filter() {
        String q=query.strip().toLowerCase(Locale.ROOT);
        results=entries.values().stream().filter(e->e.search().contains(q))
                .sorted(Comparator.comparingInt(e -> e.id().toString().equals(q) || e.id().getPath().equals(q)
                        || e.label().equalsIgnoreCase(q) ? 0 : 1)).toList();
        refresh();
    }

    private void refresh() {
        selectedPage=Math.min(selectedPage,Math.max(0,(selected.size()-1)/rows));
        var ids=List.copyOf(selected);
        for(int i=0;i<rows;i++) {
            int index=page*rows+i, at=selectedPage*rows+i;
            var a=left.get(i);
            var b=right.get(i);
            a.visible=index<results.size();
            b.visible=at<ids.size();
            if(a.visible) {
                var id=results.get(index).id();
                label(a,id,"+ ");
                a.active=selected.size()<HeldItemFilter.LIMIT && !selected.contains(id);
            }
            if(b.visible) label(b,ids.get(at),"− ");
        }
        previous.active=page>0;
        next.active=(page+1)*rows<results.size();
        previousSelected.active=selectedPage>0;
        nextSelected.active=(selectedPage+1)*rows<selected.size();
    }

    private void label(Button b,ResourceLocation id,String prefix) {
        var entry=entries.get(id);
        String name=entry==null?id.toString():entry.label();
        b.setMessage(Component.literal(font.plainSubstrByWidth(prefix+name,b.getWidth()-10)));
        b.setTooltip(Tooltip.create(Component.literal(name+"\n"+id)));
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial) {
        super.renderBackground(g,mx,my,partial);
        g.fill(x-2,y-2,x+w+2,y+h+2,0xFF9B614E);
        g.fill(x,y,x+w,y+h,0xFF242632);
        g.drawString(font,title,x+8,y+12,0xFFD9C4ED,false);
        g.drawCenteredString(font,tr("chosen").copy().append(" "+selected.size()+" / "+HeldItemFilter.LIMIT),x+3*w/4,y+38,0xFFD9C4ED);
        g.drawCenteredString(font,(page+1)+" / "+Math.max(1,(results.size()+rows-1)/rows),x+w/4,y+h-21,0xFFD9C4ED);
        g.drawCenteredString(font,(selectedPage+1)+" / "+Math.max(1,(selected.size()+rows-1)/rows),x+3*w/4,y+h-21,0xFFD9C4ED);
    }
}
