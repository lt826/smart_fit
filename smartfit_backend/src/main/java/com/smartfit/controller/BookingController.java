package com.smartfit.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import cn.dev33.satoken.stp.StpUtil;
import com.smartfit.common.result.PageVO;
import com.smartfit.common.result.Result;
import com.smartfit.common.log.Log;
import com.smartfit.dto.booking.BookingCreateRequest;
import com.smartfit.dto.booking.AuditRequest;
import com.smartfit.service.BookingService;
import com.smartfit.vo.BookingVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 预约接口:会员下单/支付/取消 + 我的预约 + 审核(教练/管理员)
 */
@RestController
@RequestMapping("/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;

    /** 会员预约场次(venue类需携带courtNo场地号) */
    @SaCheckRole("member")
    @Log(module = "预约", action = "创建预约")
    @PostMapping
    public Result<BookingVO> create(@Valid @RequestBody BookingCreateRequest req) {
        return Result.ok(bookingService.create(StpUtil.getLoginIdAsLong(), req.getSlotId(), req.getCourtNo()));
    }

    /** 场地号占用情况(venue类预约选号用):返回容量与已占用号列表 */
    @SaCheckRole("member")
    @GetMapping("/slots/{slotId}/courts")
    public Result<java.util.Map<String, Object>> courtMap(@PathVariable Long slotId) {
        return Result.ok(bookingService.courtMap(slotId));
    }

    /** 我的预约分页,可按状态筛选(仅会员) */
    @SaCheckRole("member")
    @GetMapping("/my")
    public Result<PageVO<BookingVO>> my(@RequestParam(defaultValue = "1") long page,
                                        @RequestParam(defaultValue = "10") long size,
                                        @RequestParam(required = false) String status) {
        return Result.ok(bookingService.myBookings(StpUtil.getLoginIdAsLong(), page, size, status));
    }

    /** 待支付单余额支付 */
    @Log(module = "预约", action = "余额支付")
    @PostMapping("/{id}/pay")
    public Result<Void> pay(@PathVariable Long id) {
        bookingService.pay(StpUtil.getLoginIdAsLong(), id);
        return Result.ok();
    }

    /** 会员取消(受取消截止规则约束,已支付退回余额) */
    @Log(module = "预约", action = "取消预约")
    @PostMapping("/{id}/cancel")
    public Result<Void> cancel(@PathVariable Long id) {
        bookingService.cancel(StpUtil.getLoginIdAsLong(), id);
        return Result.ok();
    }

    /** 会员删除自己的终态预约(软删除,列表不再显示) */
    @SaCheckRole("member")
    @Log(module = "预约", action = "删除预约记录")
    @DeleteMapping("/{id}")
    public Result<Void> hide(@PathVariable Long id) {
        bookingService.hideMyBooking(StpUtil.getLoginIdAsLong(), id);
        return Result.ok();
    }

    /** 审核:团课/私教由场次教练操作,场地由管理员操作(服务内校验归属) */
    @SaCheckRole(value = {"coach", "admin"}, mode = SaMode.OR)
    @Log(module = "预约审核", action = "审核预约")
    @PostMapping("/{id}/audit")
    public Result<Void> audit(@PathVariable Long id, @Valid @RequestBody AuditRequest req) {
        long operatorId = StpUtil.getLoginIdAsLong();
        boolean admin = StpUtil.hasRole("admin");
        bookingService.audit(operatorId, admin, id, req.getAction(), req.getComment());
        return Result.ok();
    }

    /** 教练:待我确认的预约(自己场次的团课/私教) */
    @SaCheckRole("coach")
    @GetMapping("/coach-pending")
    public Result<List<BookingVO>> coachPending() {
        return Result.ok(bookingService.pendingAudits(StpUtil.getLoginIdAsLong(), false));
    }

    /** 管理员:待审核的场地预约 */
    @SaCheckRole("admin")
    @GetMapping("/admin-pending")
    public Result<List<BookingVO>> adminPending() {
        return Result.ok(bookingService.pendingAudits(StpUtil.getLoginIdAsLong(), true));
    }
}
