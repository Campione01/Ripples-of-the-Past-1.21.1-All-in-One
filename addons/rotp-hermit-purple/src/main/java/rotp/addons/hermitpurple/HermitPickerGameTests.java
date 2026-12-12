package rotp.addons.hermitpurple;

import com.mojang.logging.LogUtils;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.hermitpurple.client.HermitTargetPaging;

/** The target picker's rows end above its page buttons at every GUI height, 720p at scale 3 too. */
@GameTestHolder("rotp_hp_lash")
@PrefixGameTestTemplate(false)
public final class HermitPickerGameTests {
    private HermitPickerGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_hp_lash", timeoutTicks = 20, batch = "hp_picker")
    public static void rowsStayAboveThePageButtons(GameTestHelper helper) {
        for (int height = 120; height <= 1080; height++) {
            int rows = HermitTargetPaging.rowsPerPage(height);
            int lastBottom = HermitTargetPaging.FIRST_ROW_Y + (rows - 1) * HermitTargetPaging.ROW_STEP
                    + HermitTargetPaging.ROW_HEIGHT;
            int footer = height - HermitTargetPaging.FOOTER_FROM_BOTTOM;
            helper.assertTrue(rows == 1 || lastBottom < footer,
                    "at GUI height " + height + " row " + rows + " ends at " + lastBottom + ", under the buttons at "
                            + footer);
            helper.assertTrue(lastBottom + HermitTargetPaging.ROW_STEP >= footer - 1,
                    "at GUI height " + height + " a row more would still fit: " + rows);
        }
        helper.assertTrue(HermitTargetPaging.maxPage(13, 6) == 2 && HermitTargetPaging.maxPage(0, 6) == 0,
                "page count");
        LogUtils.getLogger().info("R774_HP_PICKER_PASS {}", "page_fit");
        helper.succeed();
    }
}
