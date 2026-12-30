package cn.crownatlas;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.HouseOffer.msg;

/** North-up floor plan of the existing room. Inspecting it does not pause or move the player. */
final class HouseOfferClient extends Screen {
    private static final int EDIT = 0xff276956, STORAGE = 0xffb05e1e, WALL = 0xff594336;
    private static final int SCALE = 5;
    private final HouseOffer.View view;
    private final int columns, rows;
    private final int[] floor;
    private Button buy;
    private List<FormattedCharSequence> terms;
    private int x, y, billWidth, billHeight, textX, age;
    private boolean sent;

    static void open(HouseOffer.View view) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (mc.screen != null || mc.level.dimension() != Level.OVERWORLD || !view.sign().equals(HouseSite.sign())) {
            HouseOffer.choose(view, false);
            return;
        }
        mc.setScreen(new HouseOfferClient(view));
    }

    private HouseOfferClient(HouseOffer.View view) {
        super(msg("title"));
        this.view = view;
        var plan = HouseSite.plan();
        columns = plan.max().x() - plan.min().x() + 1;
        rows = plan.max().z() - plan.min().z() + 1;
        floor = new int[columns * rows];
        for (int j = 0; j < rows; j++) for (int i = 0; i < columns; i++) {
            int wx = plan.min().x() + i, wy = plan.min().y() + 1, wz = plan.min().z() + j;
            var pos = new BlockPos(wx, wy, wz);
            boolean shell = i == 0 || j == 0 || i == columns - 1 || j == rows - 1;
            floor[j * columns + i] = HouseSite.storage(pos) ? STORAGE
                    : plan.editable(new HouseDeed.Cell(wx, wy, wz)) ? EDIT
                    : shell && !pos.equals(HouseSite.door()) ? WALL : 0xffd6bc89;
        }
    }

    Button buy() { return buy; }

    private void confirm() {
        if (sent || !buy.active) return;
        sent = true;
        HouseOffer.choose(view, true);
        onClose();
    }

    @Override protected void init() {
        billWidth = Math.min(width - 12, 316);
        x = (width - billWidth) / 2;
        textX = x + 22 + columns * SCALE;
        terms = font.split(msg("terms"), x + billWidth - textX - 11);
        billHeight = 65 + Math.max(rows * SCALE, 40 + terms.size() * font.lineHeight);
        y = Math.max(4, height - billHeight - 13);
        int widthButton = (billWidth - 22) / 2, bottom = y + billHeight - 25;
        boolean enough = view.cash() >= view.price();
        buy = addRenderableWidget(new TravellerClient.Reply(x + 9, bottom, widthButton,
                msg(view.owned() ? "owned" : enough ? "buy" : "poor"), b -> confirm()));
        buy.active = !view.owned() && enough;
        addRenderableWidget(new TravellerClient.Reply(x + billWidth - 9 - widthButton, bottom, widthButton,
                EscortWire.msg("close"), b -> onClose()));
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        var p = minecraft.player;
        if (p == null || !p.isAlive() || p.isPassenger() || p.level().dimension() != Level.OVERWORLD
                || p.getEyePosition().distanceToSqr(Vec3.atCenterOf(view.sign())) > 25
                || ++age >= HousePurchase.LIFETIME - 40) onClose();
    }

    @Override public void removed() {
        if (!sent && minecraft.getConnection() != null) HouseOffer.choose(view, false);
    }

    private void legend(GuiGraphics g, int top, int color, String label) {
        g.fill(textX, top + 1, textX + 6, top + 7, color);
        g.drawString(font, ChartFrame.shorten(font, msg(label), x + billWidth - textX - 20),
                textX + 10, top, 0xff382f20, false);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float dt) {
        int right = x + billWidth, bottom = y + billHeight;
        g.fill(x - 1, y - 1, right + 1, bottom + 1, 0xff22180f);
        g.fill(x, y, right, bottom, 0xffbd995f);
        g.fill(x + 2, y + 2, right - 2, bottom - 2, 0xff342519);
        g.fill(x + 4, y + 22, right - 4, bottom - 29, 0xffead5a7);
        var cash = msg("cash", view.cash());
        int left = right - 11 - font.width(cash);
        g.drawString(font, ChartFrame.shorten(font, getTitle(), left - x - 14), x + 10, y + 7, 0xfff2d299, false);
        g.drawString(font, cash, left, y + 7, 0xfff2d299, false);
        for (int i = 0; i < floor.length; i++) {
            int a = x + 11 + i % columns * SCALE, b = y + 29 + i / columns * SCALE;
            g.fill(a, b, a + SCALE - 1, b + SCALE - 1, floor[i]);
        }
        g.drawString(font, view.owned() ? msg("owned") : msg("price", view.price()), textX, y + 29, WALL, false);
        legend(g, y + 43, EDIT, "inside");
        legend(g, y + 54, STORAGE, "storage");
        int line = y + 69;
        for (var part : terms) {
            g.drawString(font, part, textX, line, 0xff285041, false);
            line += font.lineHeight;
        }
        super.render(g, mx, my, dt);
    }
}
