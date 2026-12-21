	.def	@feat.00;
	.scl	3;
	.type	0;
	.endef
	.globl	@feat.00
@feat.00 = 0
	.intel_syntax noprefix
	.file	"m.6777944024a34e10-cgu.03"
	.def	_ZN5alloc7raw_vec19RawVec$LT$T$C$A$GT$8grow_one17h33da82c31c5d0cc2E;
	.scl	2;
	.type	32;
	.endef
	.section	.text$unlikely,"xr",one_only,_ZN5alloc7raw_vec19RawVec$LT$T$C$A$GT$8grow_one17h33da82c31c5d0cc2E,unique,0
	.globl	_ZN5alloc7raw_vec19RawVec$LT$T$C$A$GT$8grow_one17h33da82c31c5d0cc2E
	.p2align	4
_ZN5alloc7raw_vec19RawVec$LT$T$C$A$GT$8grow_one17h33da82c31c5d0cc2E:
.seh_proc _ZN5alloc7raw_vec19RawVec$LT$T$C$A$GT$8grow_one17h33da82c31c5d0cc2E
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	sub	rsp, 72
	.seh_stackalloc 72
	.seh_endprologue
	mov	rsi, rcx
	mov	rdx, qword ptr [rcx]
	lea	rax, [rdx + rdx]
	cmp	rax, 5
	mov	edi, 4
	cmovae	rdi, rax
	mov	r8, qword ptr [rcx + 8]
	mov	qword ptr [rsp + 40], 8
	mov	qword ptr [rsp + 32], 8
	lea	rcx, [rsp + 48]
	mov	r9, rdi
	call	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11finish_grow17h57c0a541a52c97c5E.llvm.14451530383009638114
	cmp	dword ptr [rsp + 48], 1
	je	.LBB0_2
	mov	rax, qword ptr [rsp + 56]
	mov	qword ptr [rsi + 8], rax
	mov	qword ptr [rsi], rdi
	.seh_startepilogue
	add	rsp, 72
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
.LBB0_2:
	mov	rcx, qword ptr [rsp + 56]
	mov	rdx, qword ptr [rsp + 64]
	call	_ZN5alloc7raw_vec12handle_error17hb28893f19564eb11E
	int3
	.seh_endproc

	.def	_ZN5alloc7raw_vec19RawVec$LT$T$C$A$GT$8grow_one17h7f6508ba8fc2e31eE;
	.scl	2;
	.type	32;
	.endef
	.section	.text$unlikely,"xr",one_only,_ZN5alloc7raw_vec19RawVec$LT$T$C$A$GT$8grow_one17h7f6508ba8fc2e31eE,unique,1
	.globl	_ZN5alloc7raw_vec19RawVec$LT$T$C$A$GT$8grow_one17h7f6508ba8fc2e31eE
	.p2align	4
_ZN5alloc7raw_vec19RawVec$LT$T$C$A$GT$8grow_one17h7f6508ba8fc2e31eE:
.seh_proc _ZN5alloc7raw_vec19RawVec$LT$T$C$A$GT$8grow_one17h7f6508ba8fc2e31eE
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	sub	rsp, 72
	.seh_stackalloc 72
	.seh_endprologue
	mov	rsi, rcx
	mov	rdx, qword ptr [rcx]
	lea	rax, [rdx + rdx]
	cmp	rax, 5
	mov	edi, 4
	cmovae	rdi, rax
	mov	r8, qword ptr [rcx + 8]
	mov	qword ptr [rsp + 40], 4
	mov	qword ptr [rsp + 32], 4
	lea	rcx, [rsp + 48]
	mov	r9, rdi
	call	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11finish_grow17h57c0a541a52c97c5E.llvm.14451530383009638114
	cmp	dword ptr [rsp + 48], 1
	je	.LBB1_2
	mov	rax, qword ptr [rsp + 56]
	mov	qword ptr [rsi + 8], rax
	mov	qword ptr [rsi], rdi
	.seh_startepilogue
	add	rsp, 72
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
.LBB1_2:
	mov	rcx, qword ptr [rsp + 56]
	mov	rdx, qword ptr [rsp + 64]
	call	_ZN5alloc7raw_vec12handle_error17hb28893f19564eb11E
	int3
	.seh_endproc

	.def	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11finish_grow17h57c0a541a52c97c5E.llvm.14451530383009638114;
	.scl	2;
	.type	32;
	.endef
	.section	.text$unlikely,"xr",one_only,_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11finish_grow17h57c0a541a52c97c5E.llvm.14451530383009638114,unique,2
	.globl	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11finish_grow17h57c0a541a52c97c5E.llvm.14451530383009638114
	.p2align	4
_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11finish_grow17h57c0a541a52c97c5E.llvm.14451530383009638114:
.seh_proc _ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11finish_grow17h57c0a541a52c97c5E.llvm.14451530383009638114
	push	r14
	.seh_pushreg r14
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	r11, rdx
	mov	rsi, rcx
	mov	rbx, qword ptr [rsp + 112]
	mov	r10, qword ptr [rsp + 120]
	lea	rcx, [rbx + r10]
	dec	rcx
	mov	rax, rbx
	neg	rax
	and	rax, rcx
	mul	r9
	mov	rdi, rax
	seto	al
	movabs	rcx, -9223372036854775808
	sub	rcx, rbx
	cmp	rdi, rcx
	seta	cl
	or	cl, al
	mov	r14d, 1
	je	.LBB2_2
	mov	eax, 8
	xor	edi, edi
	jmp	.LBB2_10
.LBB2_2:
	test	r11, r11
	je	.LBB2_4
	imul	r10, r11
	mov	rcx, r8
	mov	rdx, r10
	mov	r8, rbx
	mov	r9, rdi
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_realloc
	test	rax, rax
	jne	.LBB2_6
	jmp	.LBB2_9
.LBB2_4:
	test	rdi, rdi
	je	.LBB2_5
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	rcx, rdi
	mov	rdx, rbx
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	jne	.LBB2_6
.LBB2_9:
	mov	qword ptr [rsi + 8], rbx
	mov	eax, 16
	jmp	.LBB2_10
.LBB2_5:
	mov	rax, rbx
.LBB2_6:
	mov	qword ptr [rsi + 8], rax
	mov	eax, 16
	xor	r14d, r14d
.LBB2_10:
	mov	qword ptr [rsi + rax], rdi
	mov	qword ptr [rsi], r14
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r14
	.seh_endepilogue
	ret
	.seh_endproc

	.def	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11try_reserve17h0a59987d196cb902E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11try_reserve17h0a59987d196cb902E,unique,3
	.globl	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11try_reserve17h0a59987d196cb902E
	.p2align	4
_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11try_reserve17h0a59987d196cb902E:
.seh_proc _ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11try_reserve17h0a59987d196cb902E
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 80
	.seh_stackalloc 80
	.seh_endprologue
	mov	r10, rdx
	mov	r11, qword ptr [rsp + 144]
	mov	rdx, qword ptr [rcx]
	xor	esi, esi
	cmp	r11, 1
	sbb	rsi, rsi
	or	rsi, rdx
	sub	rsi, r10
	movabs	rax, -9223372036854775807
	cmp	r8, rsi
	jbe	.LBB3_3
	test	r11, r11
	jne	.LBB3_5
.LBB3_2:
	xor	eax, eax
.LBB3_3:
.LBB3_4:
	.seh_startepilogue
	add	rsp, 80
	pop	rbx
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
.LBB3_5:
	add	r8, r10
	jb	.LBB3_2
	mov	rdi, rax
	lea	rax, [rdx + rdx]
	cmp	r8, rax
	cmova	rax, r8
	xor	r8d, r8d
	cmp	r11, 1025
	setb	r8b
	cmp	r11, 1
	lea	r8, [r8 + 2*r8 + 1]
	mov	esi, 8
	cmovne	rsi, r8
	cmp	rax, rsi
	cmova	rsi, rax
	mov	rbx, rcx
	mov	r8, qword ptr [rcx + 8]
	mov	qword ptr [rsp + 40], r11
	mov	qword ptr [rsp + 32], r9
	lea	rcx, [rsp + 56]
	mov	r9, rsi
	call	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11finish_grow17h57c0a541a52c97c5E.llvm.14451530383009638114
	cmp	dword ptr [rsp + 56], 1
	jne	.LBB3_8
	mov	rax, qword ptr [rsp + 64]
	mov	rdx, qword ptr [rsp + 72]
	jmp	.LBB3_4
.LBB3_8:
	mov	rax, qword ptr [rsp + 64]
	mov	qword ptr [rbx + 8], rax
	mov	qword ptr [rbx], rsi
	mov	rax, rdi
	jmp	.LBB3_4
	.seh_endproc

	.def	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$15try_allocate_in17h12dc4dc623009a40E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$15try_allocate_in17h12dc4dc623009a40E,unique,4
	.globl	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$15try_allocate_in17h12dc4dc623009a40E
	.p2align	4
_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$15try_allocate_in17h12dc4dc623009a40E:
.seh_proc _ZN5alloc7raw_vec20RawVecInner$LT$A$GT$15try_allocate_in17h12dc4dc623009a40E
	push	r14
	.seh_pushreg r14
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbp
	.seh_pushreg rbp
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 32
	.seh_stackalloc 32
	.seh_endprologue
	mov	rbx, rdx
	mov	rsi, rcx
	mov	rax, qword ptr [rsp + 112]
	lea	rcx, [r9 + rax]
	dec	rcx
	mov	rax, r9
	neg	rax
	and	rax, rcx
	mul	rdx
	mov	r14, rax
	seto	al
	movabs	rcx, -9223372036854775808
	sub	rcx, r9
	cmp	r14, rcx
	seta	cl
	or	cl, al
	cmp	cl, 1
	jne	.LBB4_2
	mov	qword ptr [rsi + 8], 0
.LBB4_10:
	mov	eax, 1
	jmp	.LBB4_11
.LBB4_2:
	mov	rdi, r9
	test	r14, r14
	je	.LBB4_6
	mov	ebp, r8d
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	rcx, r14
	mov	rdx, rdi
	test	bpl, bpl
	je	.LBB4_8
	call	_RNvCs1Y7DaGC1cwg_7___rustc19___rust_alloc_zeroed
	test	rax, rax
	je	.LBB4_9
.LBB4_5:
	mov	qword ptr [rsi + 8], rbx
	mov	qword ptr [rsi + 16], rax
	jmp	.LBB4_7
.LBB4_6:
	mov	qword ptr [rsi + 8], 0
	mov	qword ptr [rsi + 16], rdi
.LBB4_7:
	xor	eax, eax
.LBB4_11:
	mov	qword ptr [rsi], rax
	mov	rax, rsi
	.seh_startepilogue
	add	rsp, 32
	pop	rbx
	pop	rbp
	pop	rdi
	pop	rsi
	pop	r14
	.seh_endepilogue
	ret
.LBB4_8:
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	jne	.LBB4_5
.LBB4_9:
	mov	qword ptr [rsi + 8], rdi
	mov	qword ptr [rsi + 16], r14
	jmp	.LBB4_10
	.seh_endproc

	.def	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$7reserve21do_reserve_and_handle17h7ee5951a799e94f8E;
	.scl	2;
	.type	32;
	.endef
	.section	.text$unlikely,"xr",one_only,_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$7reserve21do_reserve_and_handle17h7ee5951a799e94f8E,unique,5
	.globl	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$7reserve21do_reserve_and_handle17h7ee5951a799e94f8E
	.p2align	4
_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$7reserve21do_reserve_and_handle17h7ee5951a799e94f8E:
.seh_proc _ZN5alloc7raw_vec20RawVecInner$LT$A$GT$7reserve21do_reserve_and_handle17h7ee5951a799e94f8E
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	sub	rsp, 72
	.seh_stackalloc 72
	.seh_endprologue
	mov	rax, qword ptr [rsp + 128]
	test	rax, rax
	jne	.LBB5_2
.LBB5_1:
	xor	ecx, ecx
	call	_ZN5alloc7raw_vec12handle_error17hb28893f19564eb11E
.LBB5_2:
	add	r8, rdx
	jb	.LBB5_1
	mov	rdx, qword ptr [rcx]
	lea	r10, [rdx + rdx]
	cmp	r8, r10
	cmova	r10, r8
	xor	r8d, r8d
	cmp	rax, 1025
	setb	r8b
	cmp	rax, 1
	lea	r8, [r8 + 2*r8 + 1]
	mov	esi, 8
	cmovne	rsi, r8
	cmp	r10, rsi
	cmova	rsi, r10
	mov	rdi, rcx
	mov	r8, qword ptr [rcx + 8]
	mov	qword ptr [rsp + 40], rax
	mov	qword ptr [rsp + 32], r9
	lea	rcx, [rsp + 48]
	mov	r9, rsi
	call	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11finish_grow17h57c0a541a52c97c5E.llvm.14451530383009638114
	cmp	dword ptr [rsp + 48], 1
	je	.LBB5_4
	mov	rax, qword ptr [rsp + 56]
	mov	qword ptr [rdi + 8], rax
	mov	qword ptr [rdi], rsi
	.seh_startepilogue
	add	rsp, 72
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
.LBB5_4:
	mov	rcx, qword ptr [rsp + 56]
	mov	rdx, qword ptr [rsp + 64]
	call	_ZN5alloc7raw_vec12handle_error17hb28893f19564eb11E
	int3
	.seh_endproc

	.def	_ZN77_$LT$alloc..raw_vec..RawVec$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h06e60281cba6a42cE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN77_$LT$alloc..raw_vec..RawVec$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h06e60281cba6a42cE,unique,6
	.globl	_ZN77_$LT$alloc..raw_vec..RawVec$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h06e60281cba6a42cE
	.p2align	4
_ZN77_$LT$alloc..raw_vec..RawVec$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h06e60281cba6a42cE:
	mov	rdx, qword ptr [rcx]
	test	rdx, rdx
	je	.LBB6_1
	mov	rcx, qword ptr [rcx + 8]
	mov	r8d, 1
	jmp	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB6_1:
	ret

	.def	_ZN77_$LT$alloc..raw_vec..RawVec$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h6d6c5fc678c11dcbE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN77_$LT$alloc..raw_vec..RawVec$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h6d6c5fc678c11dcbE,unique,7
	.globl	_ZN77_$LT$alloc..raw_vec..RawVec$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h6d6c5fc678c11dcbE
	.p2align	4
_ZN77_$LT$alloc..raw_vec..RawVec$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h6d6c5fc678c11dcbE:
	mov	rdx, qword ptr [rcx]
	test	rdx, rdx
	je	.LBB7_1
	mov	rcx, qword ptr [rcx + 8]
	shl	rdx, 3
	mov	r8d, 8
	jmp	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB7_1:
	ret

	.def	_ZN77_$LT$alloc..raw_vec..RawVec$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17hb5592f316906ab9aE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN77_$LT$alloc..raw_vec..RawVec$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17hb5592f316906ab9aE,unique,8
	.globl	_ZN77_$LT$alloc..raw_vec..RawVec$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17hb5592f316906ab9aE
	.p2align	4
_ZN77_$LT$alloc..raw_vec..RawVec$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17hb5592f316906ab9aE:
	mov	rdx, qword ptr [rcx]
	test	rdx, rdx
	je	.LBB8_1
	mov	rcx, qword ptr [rcx + 8]
	shl	rdx, 2
	mov	r8d, 4
	jmp	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB8_1:
	ret

