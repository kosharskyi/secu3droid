/*
 *    SecuDroid  - An open source, free manager for SECU-3 engine control unit
 *    Copyright (C) 2026 Vitalii O. Kosharskyi. Ukraine, Kyiv
 *
 *    SECU-3  - An open source, free engine control unit
 *    Copyright (C) 2007-2026 Alexey A. Shabelnikov. Ukraine, Kyiv
 *
 *    This program is free software: you can redistribute it and/or modify
 *    it under the terms of the GNU General Public License as published by
 *    the Free Software Foundation, either version 3 of the License, or
 *    (at your option) any later version.
 *
 *    This program is distributed in the hope that it will be useful,
 *    but WITHOUT ANY WARRANTY; without even the implied warranty of
 *    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *    GNU General Public License for more details.
 *
 *    You should have received a copy of the GNU General Public License
 *    along with this program.  If not, see <http://www.gnu.org/licenses/>.
 *
 *    contacts:
 *                    http://secu-3.org
 *                    email: vetalkosharskiy@gmail.com
 */
package org.secu3.android.domain.firmware

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.secu3.android.domain.firmware.FirmwareParameters.Storage.I8
import org.secu3.android.domain.firmware.FirmwareParameters.Storage.I16
import org.secu3.android.domain.firmware.FirmwareParameters.Storage.I32
import org.secu3.android.domain.firmware.FirmwareParameters.Storage.U8
import org.secu3.android.domain.firmware.FirmwareParameters.Storage.U16
import org.secu3.android.domain.firmware.FirmwareParameters.Storage.U32

/** Raw fields of the ATmega1284 v5 def_param, detached from one inspected FLASH image. */
internal class FirmwareParameters(private val source: FirmwareInspection) {
    private val data = ByteBuffer.wrap(source.copyParameterFields()).order(ByteOrder.LITTLE_ENDIAN)

    fun read(field: Field, index: Int = 0): Long {
        val offset = field.offset(index)
        return when (field.type) {
            I8 -> data.get(offset).toLong()
            U8 -> data.get(offset).toLong() and 0xff
            I16 -> data.getShort(offset).toLong()
            U16 -> data.getShort(offset).toLong() and 0xffff
            I32 -> data.getInt(offset).toLong()
            U32 -> data.getInt(offset).toLong() and 0xffff_ffffL
        }
    }

    fun write(field: Field, value: Long, index: Int = 0) {
        require(value in field.type.range)
        val offset = field.offset(index)
        when (field.type) {
            I8, U8 -> data.put(offset, value.toByte())
            I16, U16 -> data.putShort(offset, value.toShort())
            I32, U32 -> data.putInt(offset, value.toInt())
        }
    }

    /** The value is already shifted into the masked bits of this byte. */
    fun writeBits(field: Field, mask: Int, value: Int, index: Int = 0) {
        require(field.type == U8 && mask in 1..0xff && (value and mask) == value)
        val original = read(field, index).toInt()
        write(field, ((original and mask.inv()) or value).toLong(), index)
    }

    fun editedImage(firmware: FirmwareImage): FirmwareInspection? =
        firmware.editData(source, FirmwareImage.DATA_START, data.array())

    enum class Storage(val bytes: Int, val range: LongRange) {
        I8(1, -128L..127L),
        U8(1, 0L..255L),
        I16(2, -32768L..32767L),
        U16(2, 0L..65535L),
        I32(4, Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()),
        U32(4, 0L..0xffff_ffffL),
    }

    // Offsets relative to params_t in secu3app/sources/tables.h, packed without alignment.
    enum class Field(
        private val start: Int,
        val type: Storage,
        val count: Int = 1,
        private val stride: Int = type.bytes,
    ) {
        STARTER_OFF(0, U16),
        SMAP_ABANDON(2, U16),

        LOAD_LOWER(4, U16),
        LOAD_UPPER(6, I16),
        MAP_CURVE_OFFSET(8, I16),
        MAP_CURVE_GRADIENT(10, I16),
        MAP2_CURVE_OFFSET(12, I16),
        MAP2_CURVE_GRADIENT(14, I16),
        CARB_INVERS(16, U8),

        TPS_CURVE_OFFSET(17, I16),
        TPS_CURVE_GRADIENT(19, I16),
        TPS_THRESHOLD(21, U16),

        IE_LOT(23, U16),
        IE_HIT(25, U16),
        IE_LOT_G(27, U16),
        IE_HIT_G(29, U16),
        FE_ON_THRESHOLD(31, I16),
        SHUTOFF_DELAY(33, U8),
        FUELCUT_MAP_THRD(34, U16),
        FUELCUT_CTS_THRD(36, I16),

        ANGLE_DEC_SPEED(38, I16),
        ANGLE_INC_SPEED(40, I16),
        MAX_ANGLE(42, I16),
        MIN_ANGLE(44, I16),
        ANGLE_CORR(46, I16),
        ZERO_ADV_ANG(48, U8),
        FN_GASOLINE(49, U8),
        FN_GAS(50, U8),

        IDL_FLAGS(51, U8),
        IDLING_RPM(52, U16),
        IFAC1(54, I16),
        IFAC2(56, I16),
        MINEFR(58, I16),
        IDLREG_MIN_ANGLE(60, I16),
        IDLREG_MAX_ANGLE(62, I16),
        IDLREG_TURN_ON_TEMP(64, I16),

        TMP_FLAGS(66, U8),
        VENT_ON(67, I16),
        VENT_OFF(69, I16),
        VENT_PWMFRQ(71, U16),

        MAP_ADC_FACTOR(73, U16),
        MAP_ADC_CORRECTION(75, I32),
        UBAT_ADC_FACTOR(79, U16),
        UBAT_ADC_CORRECTION(81, I32),
        TEMP_ADC_FACTOR(85, U16),
        TEMP_ADC_CORRECTION(87, I32),
        TPS_ADC_FACTOR(91, U16),
        TPS_ADC_CORRECTION(93, I32),
        AI1_ADC_FACTOR(97, U16),
        AI1_ADC_CORRECTION(99, I32),
        AI2_ADC_FACTOR(103, U16),
        AI2_ADC_CORRECTION(105, I32),

        CKPS_COGS_BTDC(109, U8),
        CKPS_IGNIT_COGS(110, U8),
        CKPS_ENGINE_CYL(111, U8),
        CKPS_COGS_NUM(112, U8),
        CKPS_MISS_NUM(113, U8),
        HALL_FLAGS(114, U8),
        HALL_WND_WIDTH(115, I16),

        IGN_CUTOFF(117, U8),
        IGN_CUTOFF_THRD(118, U16),
        HOP_START_ANG(120, I16),
        HOP_DURAT_ANG(122, U16),
        UART_DIVISOR(124, U16),
        UART_PERIOD_T_MS(126, U8),

        KNOCK_USE_KNOCK_CHANNEL(127, U8),
        KNOCK_BPF_FREQUENCY(128, U8),
        KNOCK_K_WND_BEGIN_ANGLE(129, I16),
        KNOCK_K_WND_END_ANGLE(131, I16),
        KNOCK_INT_TIME_CONST(133, U8),
        KNOCK_RETARD_STEP(134, I16),
        KNOCK_ADVANCE_STEP(136, I16),
        KNOCK_MAX_RETARD(138, I16),
        KNOCK_THRESHOLD(140, U16),
        KNOCK_RECOVERY_DELAY(142, U8),

        SM_STEPS(143, U16),
        CHOKE_RPM_IF(145, U16),
        CHOKE_CORR_TIME(147, U16, 2),

        BT_FLAGS(151, U8),
        IBTN_KEY_1(152, U8, 6),
        IBTN_KEY_2(158, U8, 6),

        UNI_FLAGS(164, U8, 6, 11),
        UNI_CONDITION1(165, U8, 6, 11),
        UNI_CONDITION2(166, U8, 6, 11),
        UNI_ON_THRD_1(167, U16, 6, 11),
        UNI_OFF_THRD_1(169, U16, 6, 11),
        UNI_ON_THRD_2(171, U16, 6, 11),
        UNI_OFF_THRD_2(173, U16, 6, 11),
        UNIOUT_12LF(230, U8),

        INJ_FLAGS(231, U8),
        INJ_CONFIG(232, U8, 2),
        INJ_FLOW_RATE(234, U16, 2),
        INJ_CYL_DISP(238, U16),
        INJ_SD_IGL_CONST(240, U32, 2),
        INJ_PRIME_COLD(248, U16),
        INJ_PRIME_HOT(250, U16),
        INJ_PRIME_DELAY(252, U8),
        INJ_CRANKTORUN_TIME(253, U16),
        INJ_AFTSTR_STROKES(255, U8),
        INJ_LAMBDA_STR_PER_STP(256, U8),
        INJ_LAMBDA_STEP_SIZE_P(257, U8),
        INJ_LAMBDA_CORR_LIMIT_P(258, U16),
        INJ_LAMBDA_SWT_POINT(260, U16),
        INJ_LAMBDA_TEMP_THRD(262, I16),
        INJ_LAMBDA_RPM_THRD(264, U16),
        INJ_LAMBDA_ACTIV_DELAY(266, U8),
        INJ_AE_TPSDOT_THRD(267, U8),
        INJ_AE_COLDACC_MULT(268, U16),

        GD_STEPS(270, U16),
        INJ_TIMING(272, I16, 2),
        FLPMP_FLAGS(276, U8),
        CHOKE_FLAGS(277, U8),
        REVLIM_LOT(278, U16),
        REVLIM_HIT(280, U16),
        INJ_TIMING_CRK(282, I16, 2),
        GD_FC_CLOSING(286, U8),
        INJ_LAMBDA_STEP_SIZE_M(287, U8),
        INJ_LAMBDA_CORR_LIMIT_M(288, U16),
        GD_LAMBDA_CORR_LIMIT_P(290, U16),
        GD_LAMBDA_CORR_LIMIT_M(292, U16),
        INJ_LAMBDA_DEAD_BAND(294, U16),

        LOAD_SRC_CFG(296, U8),
        IDL_TO_RUN_ADD(297, U8),
        RPM_ON_RUN_ADD(298, U8),
        IDL_REG_P(299, U16, 2),
        IDL_REG_I(303, U16, 2),
        IDL_COEF_THRD1(307, U8),
        IDL_COEF_THRD2(308, U8),
        IDL_INTRPM_LIM(309, U8),
        IDL_MAP_VALUE(310, U16),
        INJ_LAMBDA_SENSTYPE(312, U8),
        GD_LAMBDA_STOICHVAL(313, U16),
        INJ_LAMBDA_MS_PER_STP(315, U8),
        IDL_IACMINPOS(316, U8),
        IDL_IACMAXPOS(317, U8),
        HALL_DEGREES_BTDC(318, U16),
        VSS_PERIOD_DIST(320, U16),
        INJ_ANGLESPEC(322, U8),
        EVAP_AFBEGIN(323, U16),
        EVAP_AFSLOPE(325, U16),
        SM_FREQ(327, U8),

        AI3_ADC_FACTOR(328, U16),
        AI3_ADC_CORRECTION(330, I32),
        AI4_ADC_FACTOR(334, U16),
        AI4_ADC_CORRECTION(336, I32),

        COND_PVT_ON(340, U16),
        COND_PVT_OFF(342, U16),
        INJ_AE_DECAY_TIME(344, U8),
        COND_MIN_RPM(345, U16),
        INJ_LAMBDA_FLAGS(347, U8),
        GD_FREQ(348, U8),
        GD_MAXFREQINIT(349, U8),
        FFF_CONST(350, U16),
        MAPSEL_UNI(352, U8),
        BAROCORR_TYPE(353, U8),

        INJ_FLOODCLEAR_TPS(354, U16),
        VENT_TMR(356, U16),
        FP_TIMEOUT_STRT(358, U8),
        EH_HEATING_TIME(359, U8, 2),
        EH_TEMPER_THRD(361, U8),
        EH_HEATING_ACT(362, U8),
        EH_AFLOW_THRD(363, U16),
        INJ_MIN_PW(365, U8, 2),
        PWMFRQ(367, U16, 2),

        AI5_ADC_FACTOR(371, U16),
        AI5_ADC_CORRECTION(373, I32),
        AI6_ADC_FACTOR(377, U16),
        AI6_ADC_CORRECTION(379, I32),
        AI7_ADC_FACTOR(383, U16),
        AI7_ADC_CORRECTION(385, I32),
        AI8_ADC_FACTOR(389, U16),
        AI8_ADC_CORRECTION(391, I32),

        FUNC_FLAGS(395, U8),
        INJ_AFTSTR_STROKES1(396, U8),
        VE2_MAP_FUNC(397, U8),
        INJ_AE_TYPE(398, U8),
        INJ_AE_TIME(399, U8),
        KNOCK_SELCH(400, U8),
        KNKCLT_THRD(401, I16),
        IAC_REG_DB(403, U16),

        INJ_MAF_CONST(405, U32, 2),
        MAFLOAD_CONST(413, U32),
        ADC_FLAGS(417, U8),
        FUELCUT_UNI(418, U8),
        IGNCUT_UNI(419, U8),
        GAS_V_UNI(420, U8),
        INJ_MAX_PW(421, U16, 2),
        IGNTIM_FLAGS(425, U8),

        SHIFT_IGNTIM(426, I16),
        STBL_STR_CNT(428, U8),
        STRT_FLAGS(429, U8),
        INJ_AE_BALLANCE(430, U8),
        INJ_AE_MAPDOT_THRD(431, U8),
        INJ_XTAU_S_THRD(432, U8),
        INJ_XTAU_F_THRD(433, U8),
        WALLWET_MODEL(434, U8),
        LAMBDA_SELCH(435, U8),
        INJ_CRANKTORUN_TIME1(436, U16),

        GPS_CURVE_OFFSET(438, I16),
        GPS_CURVE_GRADIENT(440, I16),
        BT_TYPE(442, U8),
        IDL_REG_D(443, I16),
        CKPS_MTTF(445, U16),
        FPS_CURVE_OFFSET(447, I16),
        FPS_CURVE_GRADIENT(449, I16),

        LTFT_MODE(451, U8),
        LTFT_LEARN_CLT(452, I16),
        LTFT_LEARN_CLT_UP(454, I16),
        LTFT_LEARN_IAT_UP(456, I16),
        LTFT_LEARN_GRAD(458, U8),
        LTFT_LEARN_GPA(459, U16),
        LTFT_LEARN_GPD(461, U16),
        LTFT_MIN(463, I8),
        LTFT_MAX(464, I8),
        LTFT_LEARN_RPM(465, U16, 2),
        LTFT_LEARN_LOAD(469, U16, 2),
        LTFT_DEAD_BAND(473, U8, 2),

        APPS1_CURVE_OFFSET(475, I16),
        APPS1_CURVE_GRADIENT(477, I16),
        ETC_P(479, U16),
        ETC_I(481, U16),
        ETC_D(483, U16),
        ETC_NMAX_DUTY(485, U8),
        ETC_PMAX_DUTY(486, U8),
        ETC_PID_PERIOD(487, U8),
        ETC_FRICTORQ_OP(488, U8),
        ETC_FRICTORQ_CL(489, U8),
        ETC_FRICTORQ_THRD(490, U8),
        ETC_IDLEADD_MAX(491, I16),

        IRR_K_LOAD(493, U16),
        IRR_K_RPM(495, U16),
        LOAD_IDL_THRD(497, U16),
        INJPW_DEC_SPEED(499, I16),
        INJPW_INC_SPEED(501, I16);

        fun offset(index: Int): Int {
            require(index in 0 until count)
            return start + index * stride
        }
    }

    companion object {
        // Exclude the trailing reserved bytes and the EEPROM-only checksum.
        const val FIELD_BYTES = 568 - 63 - 2
    }
}
