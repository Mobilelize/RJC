	.def	@feat.00;
	.scl	3;
	.type	0;
	.endef
	.globl	@feat.00
@feat.00 = 0
	.intel_syntax noprefix
	.file	"m.6777944024a34e10-cgu.13"
	.def	_ZN44_$LT$$RF$T$u20$as$u20$core..fmt..Display$GT$3fmt17h87222bef85bdbcb9E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN44_$LT$$RF$T$u20$as$u20$core..fmt..Display$GT$3fmt17h87222bef85bdbcb9E,unique,0
	.globl	_ZN44_$LT$$RF$T$u20$as$u20$core..fmt..Display$GT$3fmt17h87222bef85bdbcb9E
	.p2align	4
_ZN44_$LT$$RF$T$u20$as$u20$core..fmt..Display$GT$3fmt17h87222bef85bdbcb9E:
	mov	r8, rdx
	mov	rax, qword ptr [rcx]
	mov	rdx, qword ptr [rcx + 8]
	mov	rcx, rax
	jmp	_ZN42_$LT$str$u20$as$u20$core..fmt..Display$GT$3fmt17h98336a0a03c6600bE

	.def	_ZN4core3ptr46drop_in_place$LT$alloc..vec..Vec$LT$u8$GT$$GT$17h506022125c7c3b3fE.llvm.934691886569438973;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core3ptr46drop_in_place$LT$alloc..vec..Vec$LT$u8$GT$$GT$17h506022125c7c3b3fE.llvm.934691886569438973,unique,1
	.globl	_ZN4core3ptr46drop_in_place$LT$alloc..vec..Vec$LT$u8$GT$$GT$17h506022125c7c3b3fE.llvm.934691886569438973
	.p2align	4
_ZN4core3ptr46drop_in_place$LT$alloc..vec..Vec$LT$u8$GT$$GT$17h506022125c7c3b3fE.llvm.934691886569438973:
	mov	rdx, qword ptr [rcx]
	test	rdx, rdx
	je	.LBB1_1
	mov	rcx, qword ptr [rcx + 8]
	mov	r8d, 1
	jmp	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB1_1:
	ret

	.def	_ZN5alloc11collections5btree3map25BTreeMap$LT$K$C$V$C$A$GT$3get17h53f23372246163edE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree3map25BTreeMap$LT$K$C$V$C$A$GT$3get17h53f23372246163edE,unique,2
	.globl	_ZN5alloc11collections5btree3map25BTreeMap$LT$K$C$V$C$A$GT$3get17h53f23372246163edE
	.p2align	4
_ZN5alloc11collections5btree3map25BTreeMap$LT$K$C$V$C$A$GT$3get17h53f23372246163edE:
.seh_proc _ZN5alloc11collections5btree3map25BTreeMap$LT$K$C$V$C$A$GT$3get17h53f23372246163edE
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	.seh_endprologue
	mov	r8, qword ptr [rcx]
	test	r8, r8
	je	.LBB2_11
	mov	rcx, qword ptr [rcx + 8]
	mov	edx, dword ptr [rdx]
	xor	eax, eax
.LBB2_2:
	movzx	r10d, word ptr [r8 + 142]
	mov	esi, r10d
	shl	esi, 3
	mov	r9, -1
	xor	r11d, r11d
	.p2align	4
.LBB2_3:
	mov	rdi, rsi
	add	rdi, r11
	je	.LBB2_6
	cmp	edx, dword ptr [r8 + 4*r9 + 100]
	setl	dil
	setg	bl
	sub	bl, dil
	add	r11, -8
	inc	r9
	cmp	bl, 1
	je	.LBB2_3
	movzx	r10d, bl
	test	r10d, r10d
	jne	.LBB2_7
	jmp	.LBB2_9
	.p2align	4
.LBB2_6:
	mov	r9, r10
.LBB2_7:
	sub	rcx, 1
	jb	.LBB2_10
	mov	r8, qword ptr [r8 + 8*r9 + 144]
	jmp	.LBB2_2
.LBB2_9:
	sub	r8, r11
	mov	rax, r8
.LBB2_10:
	.seh_startepilogue
	pop	rbx
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
.LBB2_11:
	xor	eax, eax
	.seh_startepilogue
	pop	rbx
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
	.seh_endproc

	.def	_ZN5alloc11collections5btree3map25BTreeMap$LT$K$C$V$C$A$GT$6insert17h3bcc6f4bfc4166c9E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree3map25BTreeMap$LT$K$C$V$C$A$GT$6insert17h3bcc6f4bfc4166c9E,unique,3
	.globl	_ZN5alloc11collections5btree3map25BTreeMap$LT$K$C$V$C$A$GT$6insert17h3bcc6f4bfc4166c9E
	.p2align	4
_ZN5alloc11collections5btree3map25BTreeMap$LT$K$C$V$C$A$GT$6insert17h3bcc6f4bfc4166c9E:
.seh_proc _ZN5alloc11collections5btree3map25BTreeMap$LT$K$C$V$C$A$GT$6insert17h3bcc6f4bfc4166c9E
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 112
	.seh_stackalloc 112
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	test	rax, rax
	je	.LBB3_1
	mov	r10, qword ptr [rcx + 8]
.LBB3_4:
	movzx	r11d, word ptr [rax + 142]
	mov	esi, r11d
	shl	esi, 2
	mov	r9, -1
	.p2align	4
.LBB3_5:
	test	rsi, rsi
	je	.LBB3_6
	cmp	edx, dword ptr [rax + 4*r9 + 100]
	setl	dil
	setg	bl
	sub	bl, dil
	inc	r9
	add	rsi, -4
	cmp	bl, 1
	je	.LBB3_5
	movzx	r11d, bl
	test	r11d, r11d
	je	.LBB3_11
	jmp	.LBB3_9
	.p2align	4
.LBB3_6:
	mov	r9, r11
.LBB3_9:
	sub	r10, 1
	jb	.LBB3_2
	mov	rax, qword ptr [rax + 8*r9 + 144]
	jmp	.LBB3_4
.LBB3_11:
	mov	rdx, qword ptr [rax + 8*r9 + 8]
	mov	qword ptr [rax + 8*r9 + 8], r8
	mov	eax, 1
	jmp	.LBB3_12
.LBB3_1:
	xor	eax, eax
.LBB3_2:
	mov	edx, edx
	mov	qword ptr [rsp + 40], rcx
	mov	qword ptr [rsp + 48], rax
	mov	qword ptr [rsp + 56], 0
	mov	qword ptr [rsp + 64], r9
	mov	qword ptr [rsp + 72], rdx
	lea	rcx, [rsp + 80]
	lea	rdx, [rsp + 40]
	call	_ZN5alloc11collections5btree3map5entry28VacantEntry$LT$K$C$V$C$A$GT$12insert_entry17hc2365fc7f31c0c25E
	xor	eax, eax
.LBB3_12:
	.seh_startepilogue
	add	rsp, 112
	pop	rbx
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
	.seh_endproc

	.def	_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE,unique,4
	.globl	_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE
	.p2align	4
_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE:
.Lfunc_begin0:
.seh_proc _ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	sub	rsp, 96
	.seh_stackalloc 96
	lea	rbp, [rsp + 96]
	.seh_setframe rbp, 96
	.seh_endprologue
	mov	qword ptr [rbp - 8], -2
	mov	rdi, rdx
	mov	rsi, rcx
	mov	rax, qword ptr [rdx]
	mov	qword ptr [rbp - 24], rax
	mov	r9, qword ptr [rdx + 8]
	mov	r8, qword ptr [rdx + 16]
	cmp	r8, 15
	mov	qword ptr [rbp - 32], r9
	ja	.LBB4_3
	test	r8, r8
	je	.LBB4_2
	xor	eax, eax
	xor	edx, edx
	.p2align	4
.LBB4_5:
	cmp	byte ptr [r9 + rdx], 0
	je	.LBB4_6
	inc	rdx
	cmp	r8, rdx
	jne	.LBB4_5
	mov	rdx, r8
	test	al, 1
	jne	.LBB4_10
	jmp	.LBB4_11
.LBB4_3:
	mov	byte ptr [rbp - 9], 0
.Ltmp0:
	xor	ecx, ecx
	mov	rdx, r9
	call	_ZN4core5slice6memchr14memchr_aligned17h536dbabf5bbee887E
.Ltmp1:
	jmp	.LBB4_9
.LBB4_2:
	xor	edx, edx
	xor	eax, eax
.LBB4_9:
	test	al, 1
	je	.LBB4_11
.LBB4_10:
	mov	rax, qword ptr [rdi + 16]
	mov	qword ptr [rsi + 16], rax
	vmovups	xmm0, xmmword ptr [rdi]
	vmovups	xmmword ptr [rsi], xmm0
	mov	qword ptr [rsi + 24], rdx
	jmp	.LBB4_13
.LBB4_6:
	mov	eax, 1
	test	al, 1
	jne	.LBB4_10
.LBB4_11:
	mov	rax, qword ptr [rdi + 16]
	mov	qword ptr [rbp - 48], rax
	vmovups	xmm0, xmmword ptr [rdi]
	vmovaps	xmmword ptr [rbp - 64], xmm0
	mov	byte ptr [rbp - 9], 1
.Ltmp2:
	lea	rcx, [rbp - 64]
	call	_ZN5alloc3ffi5c_str7CString19_from_vec_unchecked17h8db911ce22049aedE
.Ltmp3:
	mov	qword ptr [rsi + 8], rax
	mov	qword ptr [rsi + 16], rdx
	movabs	rax, -9223372036854775808
	mov	qword ptr [rsi], rax
.LBB4_13:
	mov	rax, rsi
	.seh_startepilogue
	add	rsp, 96
	pop	rdi
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE@IMGREL
	.section	.text,"xr",one_only,_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE,unique,4
	.seh_endproc
	.def	"?dtor$14@?0?_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$14@?0?_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE@4HA":
.seh_proc "?dtor$14@?0?_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE@4HA"
.LBB4_14:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	sub	rsp, 32
	.seh_stackalloc 32
	lea	rbp, [rdx + 96]
	.seh_endprologue
	cmp	qword ptr [rbp - 24], 0
	sete	al
	or	al, byte ptr [rbp - 9]
	test	al, 1
	jne	.LBB4_16
	mov	r8d, 1
	mov	rcx, qword ptr [rbp - 32]
	mov	rdx, qword ptr [rbp - 24]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB4_16:
	nop
	.seh_startepilogue
	add	rsp, 32
	pop	rdi
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
.Lfunc_end0:
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE,unique,4
	.seh_endproc
	.section	.xdata,"dr",associative,_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE,unique,0
	.p2align	2, 0x0
$cppxdata$_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE:
	.long	429065506
	.long	1
	.long	$stateUnwindMap$_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE@IMGREL
	.long	0
	.long	0
	.long	3
	.long	$ip2state$_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE@IMGREL
	.long	88
	.long	0
	.long	1
$stateUnwindMap$_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE:
	.long	-1
	.long	"?dtor$14@?0?_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE@4HA"@IMGREL
$ip2state$_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE:
	.long	.Lfunc_begin0@IMGREL
	.long	-1
	.long	.Ltmp0@IMGREL+1
	.long	0
	.long	.Ltmp3@IMGREL+1
	.long	-1
	.section	.text,"xr",one_only,_ZN66_$LT$T$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17ha539050ebef1330cE,unique,4

	.def	_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE,unique,5
	.globl	_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE
	.p2align	4
_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE:
.Lfunc_begin1:
.seh_proc _ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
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
	lea	rbp, [rsp + 32]
	.seh_setframe rbp, 32
	.seh_endprologue
	mov	qword ptr [rbp], -2
	mov	rsi, qword ptr [rcx]
	test	rsi, rsi
	je	.LBB5_28
	mov	r14, qword ptr [rcx + 8]
	mov	rdi, qword ptr [rcx + 16]
	test	rdi, rdi
	je	.LBB5_29
	xor	ecx, ecx
	mov	ebx, 144
	mov	rax, rsi
	jmp	.LBB5_5
	.p2align	4
.LBB5_3:
	inc	r14
	mov	eax, 0
	mov	rcx, rsi
	dec	rdi
	je	.LBB5_35
.LBB5_5:
	test	rcx, rcx
	je	.LBB5_8
	movzx	edx, word ptr [rcx + 142]
	cmp	r14, rdx
	jae	.LBB5_17
.LBB5_7:
	mov	r15, rax
	mov	rsi, rcx
	jmp	.LBB5_19
	.p2align	4
.LBB5_8:
	test	r14, r14
	je	.LBB5_13
	mov	rdx, r14
	mov	rcx, rax
	and	rdx, 7
	je	.LBB5_14
	xor	r8d, r8d
	.p2align	4
.LBB5_11:
	mov	rcx, qword ptr [rcx + 144]
	inc	r8
	cmp	rdx, r8
	jne	.LBB5_11
	mov	rax, r14
	sub	rax, r8
	cmp	r14, 8
	jae	.LBB5_15
	jmp	.LBB5_16
.LBB5_13:
	mov	rcx, rax
	jmp	.LBB5_16
.LBB5_14:
	mov	rax, r14
	cmp	r14, 8
	jb	.LBB5_16
	.p2align	4
.LBB5_15:
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	add	rax, -8
	jne	.LBB5_15
.LBB5_16:
	xor	r14d, r14d
	xor	eax, eax
	movzx	edx, word ptr [rcx + 142]
	cmp	r14, rdx
	jb	.LBB5_7
	.p2align	4
.LBB5_17:
	mov	rsi, qword ptr [rcx]
	test	rsi, rsi
	je	.LBB5_42
	lea	r15, [rax + 1]
	movzx	r14d, word ptr [rcx + 140]
	test	rax, rax
	mov	edx, 240
	cmove	rdx, rbx
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	mov	rcx, rsi
	mov	rax, r15
	cmp	r14w, word ptr [rsi + 142]
	jae	.LBB5_17
.LBB5_19:
	test	r15, r15
	je	.LBB5_3
	lea	rax, [rsi + 8*r14]
	add	rax, 152
	mov	rcx, r15
	and	rcx, 7
	je	.LBB5_24
	xor	edx, edx
	.p2align	4
.LBB5_22:
	mov	rsi, qword ptr [rax]
	lea	rax, [rsi + 144]
	inc	rdx
	cmp	rcx, rdx
	jne	.LBB5_22
	mov	rcx, r15
	sub	rcx, rdx
	cmp	r15, 8
	jb	.LBB5_25
	.p2align	4
.LBB5_26:
	mov	rax, qword ptr [rax]
	mov	rax, qword ptr [rax + 144]
	mov	rax, qword ptr [rax + 144]
	mov	rax, qword ptr [rax + 144]
	mov	rax, qword ptr [rax + 144]
	mov	rax, qword ptr [rax + 144]
	mov	rax, qword ptr [rax + 144]
	mov	rsi, qword ptr [rax + 144]
	lea	rax, [rsi + 144]
	add	rcx, -8
	jne	.LBB5_26
.LBB5_25:
	xor	r14d, r14d
	mov	eax, 0
	mov	rcx, rsi
	dec	rdi
	jne	.LBB5_5
	jmp	.LBB5_35
	.p2align	4
.LBB5_24:
	mov	rcx, r15
	cmp	r15, 8
	jae	.LBB5_26
	jmp	.LBB5_25
.LBB5_28:
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
.LBB5_29:
	test	r14, r14
	je	.LBB5_35
	mov	rax, r14
	and	rax, 7
	je	.LBB5_41
	xor	ecx, ecx
	.p2align	4
.LBB5_32:
	mov	rsi, qword ptr [rsi + 144]
	inc	rcx
	cmp	rax, rcx
	jne	.LBB5_32
	mov	rax, r14
	sub	rax, rcx
	cmp	r14, 8
	jb	.LBB5_35
	.p2align	4
.LBB5_34:
	mov	rcx, qword ptr [rsi + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rsi, qword ptr [rcx + 144]
	add	rax, -8
	jne	.LBB5_34
.LBB5_35:
	mov	rax, qword ptr [rsi]
	test	rax, rax
	je	.LBB5_39
	xor	edi, edi
	mov	ebx, 144
	.p2align	4
.LBB5_37:
	mov	rcx, rsi
	mov	rsi, rax
	sub	rdi, 1
	mov	edx, 240
	cmovb	rdx, rbx
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	mov	rax, qword ptr [rsi]
	test	rax, rax
	jne	.LBB5_37
	test	rdi, rdi
	mov	eax, 144
	mov	edx, 240
	cmove	rdx, rax
	jmp	.LBB5_40
.LBB5_39:
	mov	edx, 144
.LBB5_40:
	mov	r8d, 8
	mov	rcx, rsi
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	jmp	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB5_41:
	mov	rax, r14
	cmp	r14, 8
	jae	.LBB5_34
	jmp	.LBB5_35
.LBB5_42:
	test	rax, rax
	mov	eax, 144
	mov	edx, 240
	cmove	rdx, rax
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.Ltmp4:
	lea	rcx, [rip + anon.6a644c5cc6e7e622772e4242c1fd2087.1.llvm.934691886569438973]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
.Ltmp5:
	ud2
	.seh_handlerdata
	.long	$cppxdata$_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE@IMGREL
	.section	.text,"xr",one_only,_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE,unique,5
	.seh_endproc
	.def	"?dtor$44@?0?_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$44@?0?_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE@4HA":
.seh_proc "?dtor$44@?0?_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE@4HA"
.LBB5_44:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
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
	lea	rbp, [rdx + 32]
	.seh_endprologue
	ud2
.Lfunc_end1:
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE,unique,5
	.seh_endproc
	.section	.xdata,"dr",associative,_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE,unique,1
	.p2align	2, 0x0
$cppxdata$_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE:
	.long	429065506
	.long	1
	.long	$stateUnwindMap$_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE@IMGREL
	.long	0
	.long	0
	.long	3
	.long	$ip2state$_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE@IMGREL
	.long	32
	.long	0
	.long	1
$stateUnwindMap$_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE:
	.long	-1
	.long	"?dtor$44@?0?_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE@4HA"@IMGREL
$ip2state$_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE:
	.long	.Lfunc_begin1@IMGREL
	.long	-1
	.long	.Ltmp4@IMGREL+1
	.long	0
	.long	.Ltmp5@IMGREL+1
	.long	-1
	.section	.text,"xr",one_only,_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE,unique,5

	.section	.rdata,"dr",one_only,anon.6a644c5cc6e7e622772e4242c1fd2087.0.llvm.934691886569438973,unique,6
	.globl	anon.6a644c5cc6e7e622772e4242c1fd2087.0.llvm.934691886569438973
anon.6a644c5cc6e7e622772e4242c1fd2087.0.llvm.934691886569438973:
	.asciz	"C:\\Users\\Lize\\.rustup\\toolchains\\stable-x86_64-pc-windows-msvc\\lib/rustlib/src/rust\\library\\alloc\\src\\collections\\btree\\navigate.rs"

	.section	.rdata,"dr",one_only,anon.6a644c5cc6e7e622772e4242c1fd2087.1.llvm.934691886569438973,unique,7
	.globl	anon.6a644c5cc6e7e622772e4242c1fd2087.1.llvm.934691886569438973
	.p2align	3, 0x0
anon.6a644c5cc6e7e622772e4242c1fd2087.1.llvm.934691886569438973:
	.quad	anon.6a644c5cc6e7e622772e4242c1fd2087.0.llvm.934691886569438973
	.asciz	"\203\000\000\000\000\000\000\000X\002\000\0000\000\000"

	.section	.rdata,"dr",one_only,anon.6a644c5cc6e7e622772e4242c1fd2087.2.llvm.934691886569438973,unique,8
	.globl	anon.6a644c5cc6e7e622772e4242c1fd2087.2.llvm.934691886569438973
	.p2align	3, 0x0
anon.6a644c5cc6e7e622772e4242c1fd2087.2.llvm.934691886569438973:
	.quad	anon.6a644c5cc6e7e622772e4242c1fd2087.0.llvm.934691886569438973
	.asciz	"\203\000\000\000\000\000\000\000\306\000\000\000'\000\000"

